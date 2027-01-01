// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Numbers Home Assistant would like the tablet to have. They decide whom a touch on a familiar name calls and who is
 * taken for the door, so they count only once somebody at the tablet has seen and accepted them. The codes that open
 * a door are never part of it, nor is the camera.
 *
 * @param targets the whole list of whom to call, one `Name=Number` each; null leaves it as it is.
 * @param doors name and numbers of the doors they name; the others stay as they are.
 */
data class NumberProposal(val id: String, val targets: List<String>?, val doors: List<Door>) {
    /** Without numbers it is a new name for the door that has this place, whatever its numbers are. */
    data class Door(val slot: Int, val name: String, val number: String? = null, val call: String? = null)

    /** One line of what would be different: a name with its number before and after; null where there is none. */
    data class Change(val name: String, val door: Boolean, val before: String?, val after: String?)

    fun appliedTo(config: Config): Config = doors.fold(if (targets == null) config else config.copy(sipTargets = targets)) { now, door ->
        val old = now.door(door.slot)
        now.withDoor(old.copy(name = door.name, number = door.number ?: old.number, call = door.call ?: old.call))
    }

    /**
     * Without a number the first door stands for every caller nobody else is known by. Whoever took its number away
     * would have all of them shown as the door, with its camera and the buttons that send its codes.
     */
    fun opensToAll(config: Config): Boolean {
        val door = appliedTo(config).door(1)
        return door.dial.isEmpty() && config.door(1).dial.isNotEmpty() && (door.buttons.isNotEmpty() || door.camera.isNotEmpty())
    }

    /**
     * The codes of a door were entered for its numbers. With others they would go to somebody else at the next touch of
     * the button, and who proposes cannot be sure of what the tablet has: it reads that without a signature. Codes without
     * a number go nowhere yet, or to whoever is on the line; where they are to go is entered at the tablet.
     */
    fun movesCodes(config: Config): Boolean = doors.any { door ->
        val old = config.door(door.slot)
        val new = appliedTo(config).door(door.slot)
        old.buttons.isNotEmpty() && (old.number != new.number || old.call != new.call)
    }

    /** Whether nobody is to be asked at all. */
    fun impossible(config: Config) = opensToAll(config) || movesCodes(config)

    /** Everything that accepting this would change in [config], so that nothing is accepted unseen. */
    fun changes(config: Config): List<Change> {
        val after = appliedTo(config)
        val atDoors = (1..DoorStation.MAX).mapNotNull { slot ->
            val old = config.door(slot)
            val new = after.door(slot)
            if (old == new) null else Change(new.name.ifEmpty { old.name }, true, numbers(old, named = old.name != new.name), numbers(new, named = old.name != new.name))
        }
        val old = CallTarget.parse(config.sipTargets)
        val new = CallTarget.parse(after.sipTargets)
        val gone = (old - new.toSet()).toMutableList()
        val changed = (new - old.toSet()).map { target ->
            val before = gone.firstOrNull { it.name == target.name }?.also(gone::remove)
            Change(target.name, false, before?.number, target.number)
        }
        return atDoors + changed + gone.map { Change(it.name, false, it.number, null) }
    }

    private fun numbers(door: DoorStation, named: Boolean): String? =
        listOf(door.name.takeIf { named }.orEmpty(), door.number, door.call).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null }

    companion object {
        private const val MAX_LENGTH = 8_000
        private const val MAX_ID = 64

        /**
         * `{"id":"…","targets":["Name=Number"],"doors":[{"slot":1,"name":"…","number":"…","call":"…"}]}`; a door without
         * both numbers keeps those it has. With neither list it takes back what was proposed. Null if anything in it cannot be used.
         */
        fun parse(payload: String): NumberProposal? {
            if (payload.length > MAX_LENGTH) return null
            val fields = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject ?: return null
            if (!fields.keys.all { it in FIELDS }) return null
            val id = fields["id"].textOrNull()?.takeIf { it.length in 1..MAX_ID && plain(it) } ?: return null
            val targets = fields["targets"]?.let { list(it) { line -> line.textOrNull()?.trim()?.takeIf(::plain) } ?: return null }
            if (targets != null && !targetsValid(targets)) return null
            val doors = fields["doors"]?.let { list(it, ::door) ?: return null }.orEmpty()
            if (doors.map { it.slot }.distinct().size != doors.size) return null
            return NumberProposal(id, targets, doors)
        }

        private fun targetsValid(lines: List<String>) = lines.size <= ConfigJson.MAX_CALL_TARGETS &&
            lines.all { it.length <= ConfigJson.MAX_CALL_TARGET_LENGTH } && CallTarget.parse(lines).let { it.size == lines.size && it.distinct().size == it.size }

        private fun door(value: JsonElement): Door? {
            val fields = (value as? JsonObject)?.takeIf { it.keys == DOOR_FIELDS || it.keys == NAME_FIELDS } ?: return null
            // Stricter than at the tablet: nobody types this one in, and a number is only good if it can be called.
            fun number(key: String) = fields[key].textOrNull()?.takeIf { it.isEmpty() || CallCommand.dialable(it) }
            val named = fields.keys == NAME_FIELDS
            return Door(
                slot = (fields["slot"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 1..DoorStation.MAX } ?: return null,
                name = fields["name"].textOrNull()?.trim()?.takeIf { DoorStation.nameValid(it) && plain(it) } ?: return null,
                number = if (named) null else number("number") ?: return null,
                call = if (named) null else number("call") ?: return null,
            )
        }

        /** Nothing invisible: signs that turn the direction of writing could show another number than the one that is called. */
        private fun plain(text: String) = text.none { it.isISOControl() || it.category in HIDDEN }

        private fun <T : Any> list(value: JsonElement, item: (JsonElement) -> T?): List<T>? =
            (value as? JsonArray)?.map { item(it) ?: return null }

        private val HIDDEN = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR, CharCategory.SURROGATE, CharCategory.PRIVATE_USE, CharCategory.UNASSIGNED)
        private val FIELDS = setOf("id", "targets", "doors")
        private val DOOR_FIELDS = setOf("slot", "name", "number", "call")
        private val NAME_FIELDS = setOf("slot", "name")
    }
}

/** What became of a proposal, as Home Assistant is told. */
enum class ProposalResult(val id: String) {
    Accepted("accepted"), Refused("refused"),

    /** The tablet has these numbers already. */
    Unchanged("unchanged"),

    /** See [NumberProposal.impossible]. Nobody was asked. */
    Impossible("impossible"),
}

/** Holds the proposal that waits for somebody at the tablet; the last one counts. Not kept over a restart: Home Assistant proposes again. */
class NumberProposals(private val settings: Settings, private val scope: CoroutineScope, private val report: (NumberProposal, ProposalResult) -> Unit) {
    private val _pending = MutableStateFlow<NumberProposal?>(null)
    val pending: StateFlow<NumberProposal?> = _pending

    /** Counts the proposals, so that of two in quick succession the later one stays. */
    private var last = 0

    fun propose(proposal: NumberProposal) = look(proposal, synchronized(this) { ++last })

    private fun look(proposal: NumberProposal, mine: Int) {
        scope.launch {
            val config = settings.config.first()
            val answer = when {
                proposal.impossible(config) -> ProposalResult.Impossible
                proposal.changes(config).isEmpty() -> ProposalResult.Unchanged
                else -> null
            }
            synchronized(this@NumberProposals) {
                if (mine != last) return@launch
                _pending.value = proposal.takeIf { answer == null }
            }
            answer?.let { report(proposal, it) }
        }
    }

    /**
     * Somebody at the tablet accepted [seen] and what it would change, [shown]. If another one has come in the
     * meantime, nothing happens; if the numbers here are others by now, it is proposed again as it would be now.
     */
    fun accept(seen: NumberProposal, shown: List<NumberProposal.Change>) {
        val mine = synchronized(this) {
            if (!_pending.compareAndSet(seen, null)) return
            last
        }
        scope.launch {
            var asShown = false
            settings.update { now ->
                asShown = seen.changes(now) == shown && !seen.impossible(now)
                if (asShown) seen.appliedTo(now) else now
            }
            if (asShown) report(seen, ProposalResult.Accepted) else look(seen, mine)
        }
    }

    fun refuse(seen: NumberProposal) {
        if (_pending.compareAndSet(seen, null)) report(seen, ProposalResult.Refused)
    }

    companion object {
        fun result(proposal: NumberProposal, result: ProposalResult) = buildJsonObject {
            put("id", proposal.id)
            put("result", result.id)
        }.toString()
    }
}
