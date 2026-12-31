// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

/** Whether the phone is signed in at the telephone system. */
sealed interface PhoneStatus {
    data object Off : PhoneStatus
    data object Connecting : PhoneStatus
    data object Ready : PhoneStatus
    data class Failed(val reason: String) : PhoneStatus
    /** The telephone is wanted, but the telephone app that does the work is not installed. */
    data object Missing : PhoneStatus

    val id: String
        get() = when (this) {
            Off -> "off"
            Connecting -> "connecting"
            Ready -> "ready"
            is Failed -> "failed"
            Missing -> "missing"
        }
}

enum class CallPhase(val id: String) { Ringing("ringing"), Dialing("dialing"), Active("active") }

/**
 * The call in front. [since] is the uptime at which speaking began, 0 before that. [name] is what
 * the other side calls itself, or its number. [held] says that it waits on hold. [other] is a
 * second call behind it: one that knocks (its phase is Ringing) or one put on hold.
 */
data class PhoneCall(
    val phase: CallPhase,
    val name: String,
    val number: String,
    val since: Long = 0L,
    val muted: Boolean = false,
    val held: Boolean = false,
    val other: PhoneCall? = null,
) {
    /** Whether this is the door intercom. Without a [doorNumber] every call may be the door; with one only that call is. */
    fun isDoor(doorNumber: String) = doorNumber.isBlank() || number == doorNumber

    /** Also where the door knocks or waits behind this call. */
    fun involvesDoor(doorNumber: String) = isDoor(doorNumber) || other?.isDoor(doorNumber) == true
}

/**
 * The account the telephone signs in with. [certificate] is the telephone system's own certificate that somebody
 * accepted (Base64), and then the only one that will do; empty for what Android trusts.
 */
data class PhoneLine(
    val enabled: Boolean,
    val server: String,
    val user: String,
    val transport: String,
    val password: String,
    val certificate: String = "",
)

/** What is wrong with a certificate over which signing in failed. */
enum class CertificateFault(val id: String) {
    /** The telephone system made it itself: it can be accepted. */
    Unknown("unknown"),

    /** Issued by somebody else who is not trusted, or made for another address: accepting it alone would not do. */
    Authority("authority"),

    /** Made by the telephone system itself, but not valid at the tablet's date. */
    Expired("expired"),
}

/** A certificate that [server], as it was entered, showed and that was refused; [encoded] is the whole of it in Base64. */
data class PhoneCertificate(val encoded: String, val fault: CertificateFault, val server: String) {
    companion object {
        /** The longest one that is handed on or stored. Usual ones have a quarter of that. */
        const val MAX_LENGTH = 8_000
    }
}

/** What both the launcher and the telephone app hold a number or a key to be. */
object PhoneRules {
    /** A key of the telephone keypad. */
    fun isKey(c: Char) = c in '0'..'9' || c == '*' || c == '#' || c in 'A'..'D'

    /**
     * A number or name a call can go to: no blanks or signs that would change where it goes. Letters and digits are
     * those of ASCII: what a telephone system makes of the others is not known, and some look like these.
     */
    fun dialable(number: String) =
        number.isNotEmpty() && number.length <= 64 && number.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "+*#-_." }
}
