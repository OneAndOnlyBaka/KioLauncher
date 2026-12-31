// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaTest {
    private fun shown(payload: String) = (NotifyJson.parse(payload) as? NotifyCommand.Show)?.message
    private fun media(list: String) = shown("""{"id":"a","message":"x","media":$list}""")?.media
    private fun message(id: String, vararg media: Media, call: CallUse = CallUse.Never) = NotifyMessage(id, "", "x", emptyList(), 0, false, media.toList(), call)
    private fun camera(name: String, priority: Int = 0, label: String = "") = Media(Media.Kind.Camera, "camera.$name", label, priority)
    private fun image(source: String, priority: Int = 0) = Media(Media.Kind.Image, source, "", priority)

    @Test
    fun `streams and pictures are read together with the question`() {
        val message = shown(
            """{"id":"door","message":"Open?","actions":[{"id":"yes"}],"call":true,"media":[
                {"camera":"camera.garden","label":" Garden ","priority":10},{"image":"/local/a.jpg?v=2"},
                {"image":"image.last_visit"},{"image":"camera.garden"},{"image":"https://example.org/a.png"}]}""",
        )!!
        val expected = listOf(camera("garden", 10, "Garden"), image("/local/a.jpg?v=2"), image("image.last_visit"), image("camera.garden"), image("https://example.org/a.png"))
        assertEquals(expected, message.media)
        assertEquals(CallUse.Also, message.call)
        assertEquals(listOf(NotifyAction("yes", "yes")), message.actions)
    }

    @Test
    fun `what cannot be shown is refused as a whole`() {
        for (
        entry in listOf(
            """{"camera":"light.garden"}""", """{"camera":"camera.Garden"}""", """{"camera":"camera.a/../../b"}""", """{"camera":"camera.a?x=1"}""",
            """{"camera":"rtsp://user:word@camera/1"}""", """{"camera":"/api/states"}""", """{"camera":5}""",
            """{"image":"file:///etc/hosts"}""", """{"image":"content://x/1"}""", """{"image":"//other.example/a"}""", """{"image":"rtsp://camera/1"}""",
            """{"image":"sensor.a"}""", """{"image":""}""", """{"image":"/a b"}""",
            """{"camera":"camera.a","image":"image.a"}""", """{"camera":"camera.a","priority":"high"}""", """{"camera":"camera.a","priority":1.5}""",
            "{}", "5", "\"camera.a\"",
        )
        ) assertNull(entry, media("[$entry]"))
        assertNull(media("""{"camera":"camera.a"}"""))
        assertNull(media("[" + List(13) { """{"camera":"camera.a$it"}""" }.joinToString() + "]"))
        assertEquals(12, media("[" + List(12) { """{"camera":"camera.a$it"}""" }.joinToString() + "]")!!.size)
        assertEquals(emptyList<Media>(), media("null"))
    }

    @Test
    fun `a message may be made of pictures alone`() {
        assertEquals(listOf(camera("a")), shown("""{"id":"a","media":[{"camera":"camera.a"}]}""")!!.media)
        assertEquals(NotifyCommand.Remove("a"), NotifyJson.parse("""{"id":"a","media":[]}"""))
    }

    @Test
    fun `use with a call`() {
        fun call(value: String) = shown("""{"message":"x","call":$value}""")
        assertEquals(CallUse.Never, shown("""{"message":"x"}""")!!.call)
        assertEquals(CallUse.Never, call("false")!!.call)
        assertEquals(CallUse.Never, call("null")!!.call)
        assertEquals(CallUse.Also, call("true")!!.call)
        assertEquals(CallUse.Only, call("\"only\"")!!.call)
        for (wrong in listOf("\"yes\"", "\"true\"", "1", "[]", "{}")) assertNull(wrong, call(wrong))
    }

    @Test
    fun `a message for a call only does not wait for one for ever`() {
        assertEquals(60, shown("""{"message":"x","call":"only"}""")!!.timeoutSeconds)
        assertEquals(60, shown("""{"message":"x","call":"only","timeout":0}""")!!.timeoutSeconds)
        assertEquals(20, shown("""{"message":"x","call":"only","timeout":20}""")!!.timeoutSeconds)
        assertEquals(0, shown("""{"message":"x","call":true}""")!!.timeoutSeconds)
    }

    @Test
    fun `an update carries pictures and nothing else`() {
        assertEquals(
            NotifyCommand.Update("door", listOf(camera("a", 5)), true),
            NotifyJson.parse("""{"id":"door","update":true,"wake":true,"message":"ignored","media":[{"camera":"camera.a","priority":5}]}"""),
        )
        assertEquals(NotifyCommand.Update("door", emptyList(), false), NotifyJson.parse("""{"id":"door","update":true,"media":[]}"""))
        assertNull(NotifyJson.parse("""{"id":"door","update":true}"""))
        assertNull(NotifyJson.parse("""{"id":"door","update":true,"media":[{"camera":"x"}]}"""))
    }

    @Test
    fun `everything outlasts a restart`() {
        val waiting = listOf(message("a", camera("a", 3, "A"), image("/local/x.jpg"), call = CallUse.Only), message("b", call = CallUse.Also), message("c"))
            .map { StoredMessage(it.copy(timeoutSeconds = 60), 5) }
        assertEquals(waiting, NotifyJson.restore(NotifyJson.store(waiting)))
    }

    @Test
    fun `priority decides, then the order they were sent in, and nothing comes twice`() {
        val older = message("older", camera("a"), camera("b", 5), image("/local/x.jpg"))
        val newer = message("newer", camera("c"), camera("a", 9), camera("d", -1))
        assertEquals(
            listOf("camera.a", "camera.b", "camera.c", "/local/x.jpg", "camera.d"),
            Gallery.inOrder(listOf(newer, older)).map { it.source },
        )
        // A stream and a still of the same camera are two things.
        assertEquals(2, Gallery.inOrder(listOf(message("a", camera("a"), image("camera.a")))).size)
    }

    @Test
    fun `where a message is shown`() {
        val card = message("card")
        val pictures = message("pictures", camera("a"))
        val also = message("also", camera("b"), call = CallUse.Also)
        val question = message("question", call = CallUse.Also)
        val only = message("only", camera("c"), call = CallUse.Only)
        val all = listOf(card, also, pictures, question, only)

        // The older card waits beneath the pictures instead of covering them.
        assertEquals(listOf(question), Gallery.cards(all, inCall = false))
        assertEquals(listOf(card, question), Gallery.cards(listOf(card, question, only), inCall = false))
        assertEquals(pictures, Gallery.front(all, inCall = false))
        assertEquals(also, Gallery.front(all - pictures, inCall = false))
        assertNull(Gallery.front(listOf(card, only), inCall = false))

        assertEquals(listOf(card), Gallery.cards(all, inCall = true))
        assertNull(Gallery.front(all, inCall = true))
        assertEquals(listOf(only, question, also), Gallery.atCall(all))
    }

    @Test
    fun `beside the camera of a door the same one is not shown twice`() {
        val yard = Media(Media.Kind.Camera, "camera.yard")
        val garage = Media(Media.Kind.Camera, "camera.garage", priority = 5)
        val door = Media(Media.Kind.Camera, "camera.door", priority = 9)
        assertEquals(listOf(garage, yard), Gallery.beside(listOf("camera.door"), listOf(yard, door, garage, yard)))
        assertEquals(listOf(door, yard), Gallery.beside(emptyList(), listOf(yard, door)))
    }
}
