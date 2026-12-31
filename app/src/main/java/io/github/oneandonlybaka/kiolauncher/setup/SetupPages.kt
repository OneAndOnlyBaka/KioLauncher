// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.backup.kept
import io.github.oneandonlybaka.kiolauncher.backup.Forgotten
import android.content.Context
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.backup.SealedBackup
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureCheck
import io.github.oneandonlybaka.kiolauncher.mqtt.SignatureSetup
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import java.time.Instant
import java.time.ZoneId

/**
 * The pages of the setup web page as HTML. Every text that does not come from this file is
 * escaped before it goes into a page; secrets are never written into one, only whether one is stored.
 */
internal class SetupPages(
    private val context: Context,
    private val secrets: Secrets,
    private val mqttStatus: () -> MqttStatus,
    private val phoneStatus: () -> PhoneStatus,
    private val phoneInstalled: () -> Boolean,
    private val signature: SignatureSetup,
    private val signatureCheck: () -> SignatureCheck?,
) {
    /** A text of the launcher in the tablet's language, safe for the page. */
    fun text(id: Int, vararg args: Any) = SetupHttp.escape(context.getString(id, *args))

    /** A page that says one thing and offers nothing. */
    fun message(id: Int) = page(null, text(id))

    fun login(wrong: Boolean) = page(
        null,
        buildString {
            if (wrong) append("<p class=\"err\">${text(R.string.setup_web_wrong_code)}</p>")
            append("<form method=\"post\" action=\"/login\"><label>${text(R.string.setup_web_code)}")
            append("<input type=\"text\" name=\"code\" inputmode=\"numeric\" autocomplete=\"off\" maxlength=\"7\" autofocus></label>")
            append("<small>${text(R.string.setup_web_code_hint)}</small>")
            append("<button type=\"submit\">${text(R.string.setup_web_login)}</button></form>")
        },
    )

    /**
     * The page of one [section] with [values] in its fields. The fields named in [errors] are marked as
     * not taken; [notice] is a line of good news above the form and [problem] one of bad news, both
     * already escaped. The secrets named in [dropped] were typed but neither stored nor sent back, so
     * the page asks for them once more.
     */
    fun form(
        section: SetupSection,
        config: Config,
        offer: SetupOffer,
        values: Map<String, String>,
        errors: Set<String> = emptySet(),
        dropped: Set<String> = emptySet(),
        notice: String? = null,
        problem: String? = null,
    ) = page(
        section.path,
        buildString {
            if (notice != null) append("<p class=\"ok\">$notice</p>")
            if (problem != null) append("<p class=\"err\">$problem</p>")
            if (errors.isNotEmpty()) append("<p class=\"err\">${text(R.string.setup_web_not_saved)}</p>")
            val refresh = "<a href=\"${section.path}\">${text(R.string.setup_web_refresh)}</a>"
            if (section == SetupSection.Connection) append("<p>${text(R.string.setup_web_status)} ${statusText()} $refresh</p>")
            if (section == SetupSection.Phone) append("<p>${text(R.string.phone)}: ${phoneText()} $refresh</p>")
            append("<form method=\"post\" action=\"${section.path}\">")
            for (row in SetupForm.rows(section, config, offer)) when (row) {
                is Heading -> append("<h2>${text(row.text)}</h2>")
                is Note -> append("<p><small>${caption(row.text)}</small></p>")
                is FoldStart -> append("<details${if (row.open || errors.isNotEmpty()) " open" else ""}><summary>${caption(row.text)}</summary>")
                FoldEnd -> append("</details>")
                is SetupField -> field(row, values[row.name].orEmpty(), row.name in errors, row.name in dropped)
            }
            append("<button type=\"submit\" name=\"then\" value=\"stay\">${text(R.string.save)}</button>")
            append("<button type=\"submit\" name=\"then\" value=\"off\" class=\"alt\">${text(R.string.setup_web_save_off)}</button>")
            append("</form>")
            if (section == SetupSection.Connection) signature(config)
            if (section == SetupSection.Home) picture()
            if (section == SetupSection.Device) backup()
        },
    )

    private fun StringBuilder.picture() {
        append("<h2>${text(R.string.setup_web_picture)}</h2>")
        append("<form method=\"post\" action=\"/background\" enctype=\"multipart/form-data\">")
        append("<label>${text(R.string.setup_web_picture_hint)}<input type=\"file\" name=\"$PICTURE_FILE\" accept=\"image/*\" required></label>")
        append("<button type=\"submit\" class=\"alt\">${text(R.string.setup_web_picture_use)}</button></form>")
    }

    /** Making the key and getting it to Home Assistant. Whoever is on this page may have it: they can change every setting anyway. */
    private fun StringBuilder.signature(config: Config) {
        append("<h2>${text(R.string.signature_key_title)}</h2>")
        val line = signature.line(config)
        if (line == null) {
            append("<form method=\"post\" action=\"$SIGNATURE_NEW\"><button type=\"submit\" class=\"alt\">${text(R.string.signature_create)}</button></form>")
            return
        }
        append("<p>${SetupHttp.escape(signature.status(config, signatureCheck()))}</p>")
        append("<form method=\"post\" action=\"$SIGNATURE_FILE\"><small>${text(R.string.signature_file_hint)}</small>")
        append("<button type=\"submit\" class=\"alt\">${text(R.string.signature_save_file)}</button></form>")
        append("<p><small>${text(R.string.signature_line_hint)}</small><br><code>${SetupHttp.escape(line)}</code></p>")
        append("<form method=\"post\" action=\"$SIGNATURE_NEW\"><small>${text(R.string.signature_new_key_hint)}</small>")
        append("<button type=\"submit\" class=\"alt\">${text(R.string.signature_new_key)}</button></form>")
    }

    private fun StringBuilder.backup() {
        append("<h2>${text(R.string.backup)}</h2><small>${text(R.string.backup_hint)}</small>")
        append("<form method=\"post\" action=\"/backup\"><label>${text(R.string.backup_password)}")
        append("<input type=\"text\" name=\"$BACKUP_PASSWORD\" autocomplete=\"off\" autocapitalize=\"none\" minlength=\"${SealedBackup.MIN_PASSWORD}\" maxlength=\"${SealedBackup.MAX_PASSWORD}\" required>")
        append("<small>${text(R.string.backup_password_hint, SealedBackup.MIN_PASSWORD)}</small></label>")
        append("<button type=\"submit\" class=\"alt\">${text(R.string.backup_save)}</button></form>")
        append("<form method=\"post\" action=\"/restore\" enctype=\"multipart/form-data\">")
        append("<label>${text(R.string.backup_restore)}<input type=\"file\" name=\"$BACKUP_FILE\" required></label>")
        append("<label>${text(R.string.backup_password_of_file)}<input type=\"password\" name=\"$BACKUP_PASSWORD\" autocomplete=\"new-password\"></label>")
        append("<button type=\"submit\" class=\"alt\">${text(R.string.setup_web_login)}</button></form>")
    }

    /** Asks before a backup replaces everything on the tablet called [tablet]. [id] tells which backup was shown. */
    fun restore(id: String, tablet: String, alarms: Int, newServers: List<String>, sameTablet: Boolean, sealed: Boolean) = page(
        SetupSection.Device.path,
        buildString {
            append("<h2>${SetupHttp.escape(tablet)}</h2><p>${text(R.string.backup_question, alarms)}</p>")
            if (!sealed) append("<p class=\"err\">${text(R.string.backup_unprotected)}</p>")
            if (newServers.isNotEmpty()) append("<p>${text(R.string.backup_new_servers, newServers.joinToString())}</p>")
            append("<form method=\"post\" action=\"/restore/confirm\"><input type=\"hidden\" name=\"id\" value=\"$id\">")
            if (sameTablet) {
                append("<input type=\"hidden\" name=\"replaces\" value=\"on\">")
            } else {
                append("<label><input type=\"checkbox\" name=\"replaces\"> ${text(R.string.backup_replaces)}")
                append("<small>${text(R.string.backup_replaces_hint)}</small></label>")
            }
            append("<button type=\"submit\">${text(R.string.backup_replace)}</button> <a href=\"${SetupSection.Device.path}\">${text(R.string.cancel)}</a></form>")
        },
    )

    /** Which photos the clock shows; [body] comes from [PhotoPage]. */
    fun photos(body: String) = page(PhotoPage.PATH, body)

    /** What is known of the certificate, and the forms to replace it. [message] tells what has just happened. */
    fun certificate(shown: SetupServer.Shown, message: Int? = null, good: Boolean = true) = page(
        "/certificate",
        buildString {
            if (message != null) append("<p class=\"${if (good) "ok" else "err"}\">${text(message)}</p>")
            append("<h2>${text(R.string.setup_cert)}</h2><p>${certificateText(context, shown).let(SetupHttp::escape)}</p>")
            append("<p>SHA-256<br><code>${shown.fingerprint}</code></p>")
            append("<form method=\"post\" action=\"/certificate\" enctype=\"multipart/form-data\">")
            append("<h2>${text(R.string.setup_cert_own)}</h2><small>${text(R.string.setup_cert_hint)}</small>")
            append("<label>${text(R.string.setup_cert_file)}<input type=\"file\" name=\"$CERTIFICATE_FILE\" required></label>")
            append("<label>${text(R.string.setup_cert_key_file)}<input type=\"file\" name=\"$KEY_FILE\"></label>")
            append("<label>${text(R.string.setup_cert_password)}<input type=\"password\" name=\"$CERTIFICATE_PASSWORD\" autocomplete=\"new-password\"></label>")
            append("<button type=\"submit\">${text(R.string.setup_cert_use)}</button></form>")
            if (shown.own) {
                append("<form method=\"post\" action=\"/certificate/reset\">")
                append("<button type=\"submit\" class=\"alt\">${text(R.string.setup_cert_reset)}</button></form>")
            }
        },
    )

    /** One field with its label and what is to be said about it. A secret never shows what is stored. */
    private fun StringBuilder.field(field: SetupField, value: String, bad: Boolean, dropped: Boolean) {
        val label = caption(field.label)
        val name = "name=\"${SetupHttp.escape(field.name)}\""
        val shown = SetupHttp.escape(value)
        append("<label${if (bad || dropped) " class=\"bad\"" else ""}>")
        when (field.kind) {
            FieldKind.Switch -> {
                append("<input type=\"hidden\" name=\"${SetupHttp.escape(SetupForm.shownMark(field.name))}\" value=\"1\">")
                append("<input type=\"checkbox\" $name${if (value == SetupForm.ON) " checked" else ""}> $label")
            }
            FieldKind.Choice -> {
                append("$label<select $name>")
                for ((option, title) in field.options) {
                    append("<option value=\"${SetupHttp.escape(option)}\"${if (option == value) " selected" else ""}>${caption(title)}</option>")
                }
                append("</select>")
            }
            FieldKind.Lines -> append("$label<textarea $name rows=\"4\">$shown</textarea>")
            // Browsers fill in stored passwords in spite of "off", also where none is asked for.
            FieldKind.Secret -> append("$label<input type=\"password\" $name autocomplete=\"new-password\">")
            FieldKind.Number -> {
                val range = field.range?.let { " min=\"${it.first}\" max=\"${it.last}\"" }.orEmpty()
                append("$label<input type=\"number\" $name$range value=\"$shown\">")
            }
            FieldKind.Time -> append("$label<input type=\"time\" $name value=\"$shown\">")
            FieldKind.Url -> append("$label<input type=\"text\" inputmode=\"url\" autocapitalize=\"none\" autocomplete=\"off\" $name value=\"$shown\">")
            FieldKind.Text -> append("$label<input type=\"text\" autocomplete=\"off\" $name value=\"$shown\">")
        }
        if (bad) append("<small class=\"err\">${text(R.string.setup_web_invalid)}</small>")
        if (dropped) append("<small class=\"err\">${text(R.string.setup_web_enter_again)}</small>")
        if (field.kind == FieldKind.Secret) append("<small>${text(if (isStored(field.name)) R.string.setup_web_secret_stored else R.string.setup_web_secret_none)}</small>")
        field.hint?.let { append("<small>${caption(it)}</small>") }
        append("</label>")
    }

    private fun isStored(secret: String) = Forgotten.entries.firstOrNull { SetupApi.name(it) == secret }?.let { secrets.kept(it).value.isNotEmpty() } == true

    /** Some labels of the tablet end in the value ("Blur image: 5"); here it stands in the field. */
    private fun caption(caption: Caption): String = when {
        caption.plain != null -> SetupHttp.escape(caption.plain)
        caption.args.isNotEmpty() -> text(caption.id, *caption.args.toTypedArray())
        else -> SetupHttp.escape(context.getString(caption.id).let { if ("%1$" in it) it.substringBefore(':').trim() else it })
    }

    private fun phoneText() = when (val status = phoneStatus()) {
        PhoneStatus.Off -> text(R.string.phone_status_off)
        PhoneStatus.Connecting -> text(R.string.phone_status_connecting)
        PhoneStatus.Ready -> text(R.string.phone_status_ready)
        is PhoneStatus.Failed -> text(R.string.phone_status_failed, status.reason)
        PhoneStatus.Missing -> text(R.string.phone_status_missing)
    }

    private fun statusText() = when (val status = mqttStatus()) {
        MqttStatus.Off -> text(R.string.mqtt_status_off)
        MqttStatus.Connecting -> text(R.string.mqtt_status_connecting)
        MqttStatus.Connected -> text(R.string.mqtt_status_connected)
        MqttStatus.ConnectedOld -> text(R.string.mqtt_status_connected_old)
        MqttStatus.Unprotected -> text(R.string.mqtt_status_plain)
        is MqttStatus.Failed -> text(R.string.mqtt_status_failed, status.reason)
    }

    /** @param current the page this is, to mark it in the menu; null where there is no menu. */
    private fun page(current: String?, body: String) = """<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>KioLauncher</title><style>
body{font-family:system-ui,sans-serif;background:#14181c;color:#e8eaed;margin:0;padding:1.2rem}
main{max-width:34rem;margin:0 auto}h1{font-size:1.4rem}h2{font-size:1.1rem;margin-top:1.8rem}
summary{cursor:pointer;margin-top:1.4rem;font-weight:600}label{display:block;margin-top:.9rem}small{display:block;color:#9aa3ad;margin-top:.2rem}
input[type=text],input[type=password],input[type=number],input[type=time],select,textarea{width:100%;box-sizing:border-box;margin-top:.3rem;padding:.6rem;font-size:1rem;border-radius:.4rem;border:1px solid #47515c;background:#1f262d;color:inherit}
.bad input,.bad textarea,.bad select{border-color:#ff7b72}.err,small.err{color:#ff9d96}.ok{color:#8fd694}
button{margin:1.4rem .6rem 0 0;padding:.7rem 1.1rem;font-size:1rem;border-radius:.4rem;border:0;background:#8ab4f8;color:#10151a}
button.alt{background:#39434e;color:#e8eaed}a{color:#8ab4f8}code{word-break:break-all}
nav{display:flex;flex-wrap:wrap;gap:.4rem}nav a{padding:.45rem .8rem;border-radius:.4rem;background:#1f262d;text-decoration:none}nav a[aria-current]{background:#8ab4f8;color:#10151a}.list button{display:block;width:100%;margin:.5rem 0 0;text-align:start}input[type=file]{display:block;margin-top:.4rem;max-width:100%}
</style></head><body><main><h1>KioLauncher</h1>${menu(current)}$body</main></body></html>"""

    private fun menu(current: String?): String {
        if (current == null) return ""
        val entries = SetupSection.shown(phoneInstalled()).map { it.path to it.title } + (PhotoPage.PATH to R.string.clock_photos) + ("/certificate" to R.string.setup_cert_file)
        return entries.joinToString("", "<nav>", "</nav>") { (path, title) ->
            "<a href=\"$path\"${if (path == current) " aria-current=\"page\"" else ""}>${text(title)}</a>"
        }
    }

    companion object {
        const val PICTURE_FILE = "picture"
        const val BACKUP_FILE = "backup"
        const val BACKUP_PASSWORD = "backup_password"
        const val CERTIFICATE_FILE = "certificate"
        const val KEY_FILE = "key"
        const val CERTIFICATE_PASSWORD = "password"
        const val SIGNATURE_FILE = "/signature/file"
        const val SIGNATURE_NEW = "/signature/new"

        /** Whose certificate it is and how long it lasts, for the page and for the tablet. */
        fun certificateText(context: Context, shown: SetupServer.Shown): String {
            val until = shown.until.atZone(ZoneId.systemDefault()).format(TimeFormat.date("dMMMMyyyy", "d. MMMM yyyy"))
            val text = when {
                !shown.own -> R.string.setup_cert_is_tablets
                shown.until < Instant.now() -> R.string.setup_cert_is_expired
                else -> R.string.setup_cert_is_own
            }
            return context.getString(text, until)
        }

        fun reason(problem: CertificateUpload.Problem?): Int = when (problem) {
            null -> R.string.setup_cert_changed
            CertificateUpload.Problem.Unreadable -> R.string.setup_cert_unreadable
            CertificateUpload.Problem.Encrypted -> R.string.setup_cert_encrypted
            CertificateUpload.Problem.NoPair -> R.string.setup_cert_no_pair
            CertificateUpload.Problem.NotValidNow -> R.string.setup_cert_not_valid
            CertificateUpload.Problem.Unsuitable -> R.string.setup_cert_unsuitable
        }
    }
}
