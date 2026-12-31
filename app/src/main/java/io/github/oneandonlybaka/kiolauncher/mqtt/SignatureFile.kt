// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

/**
 * The file that lets Home Assistant sign commands and check answers, `custom_templates/kiolauncher.jinja`.
 *
 * Everybody who may write a template there can have things signed; that cannot be helped. But they must not get at
 * the key itself, so it stays inside a macro that cannot be imported. Whoever imports the file "with context" can put
 * functions of their own in the place of Home Assistant's (`sha256`, `namespace`), so inside that macro only
 * filters are used: these cannot be replaced. For the same reason the time, which comes from a function, is
 * compared with the clock by a filter before anything is signed: otherwise commands could be signed for next year.
 */
object SignatureFile {
    const val NAME = "kiolauncher.jinja"

    /** The line of one tablet among the keys. [base] is the beginning of its topics. */
    fun line(base: String, key: String) = "  '$base': '$key',"

    fun text(base: String, key: String): String = TEMPLATE.replace("@LINE@", line(base, key))

    /** Signs what an entity sends to [topic]. */
    fun sign(topic: String, value: String = "value") = "{% from '$NAME' import kio_sign %}{{ kio_sign('$topic', $value) }}"

    /**
     * What the display's light sends to [topic]: the command as [io.github.oneandonlybaka.kiolauncher.device.LightCommand]
     * reads it. Home Assistant counts brightness up to 255, the tablet in percent.
     */
    fun light(topic: String, on: Boolean): String = buildString {
        append("{% from '$NAME' import kio_sign %}{% set c = {'state': '${if (on) "ON" else "OFF"}'} %}")
        if (on) append("{% if brightness is defined %}{% set c = dict(c, brightness=((brightness / 2.55) | round | int)) %}{% endif %}")
        append("{% if transition is defined %}{% set c = dict(c, transition=transition) %}{% endif %}")
        append("{{ kio_sign('$topic', c) }}")
    }

    /** What the sensor for the check shows of the message on [topic]. The time does not matter: it is kept by the broker. */
    fun verified(topic: String) =
        "{% from '$NAME' import kio_valid %}{{ (value | from_json).state if kio_valid('$topic', value, 0) == 'yes' else 'wrong key' }}"

    /**
     * What an entity makes of a state the tablet signed on [topic]: the state if it is good, otherwise [refused].
     * Good is what was signed within the last minute and not before the one the entity has: that one's time
     * is kept as an attribute, see [stateTime]. After its start Home Assistant finds states at the broker that are older;
     * it says that it is there, and the tablet signs them anew.
     *
     * Made of nothing but `kio_valid`, so that a file saved by an earlier version will do.
     */
    fun state(topic: String, refused: String) = judge(topic) + "{{ d.state if good else $refused }}"

    /** The attributes that go with [state]. */
    fun stateTime(topic: String) = judge(topic) + "{{ {'signed': d.t if good else last} | to_json }}"

    private fun judge(topic: String) = "{% from '$NAME' import kio_valid %}{% set last = this.attributes.get('signed', 0) %}" +
        "{% set d = value | from_json(default={}) %}{% set good = kio_valid('$topic', value) == 'yes' and d.t >= last %}"

    private val TEMPLATE = """
{#- KioLauncher: signs commands to the tablets and checks their answers. The keys are secret: do not share this file. -#}
{%- macro _kio_mac(topic, time, text) -%}
{%- set keys = {
@LINE@
} -%}
{%- for base in keys if (topic ~ '').startswith(base ~ '/') and '\n' not in (topic ~ '') and time is integer -%}
{%- if loop.first -%}
{{- (keys[base] ~ '\n2\n' ~ ((keys[base] ~ '\n1\n' ~ time ~ '\n' ~ topic ~ '\n' ~ text) | sha256)) | sha256 -}}
{%- endif -%}
{%- endfor -%}
{%- endmacro -%}

{#- What to send to a topic of a tablet instead of the plain payload. Empty if there is no key for it. -#}
{%- macro kio_sign(topic, payload) -%}
{%- set text = payload if payload is string else (payload | to_json if payload is mapping or payload is sequence else payload | string) -%}
{%- set time = (now().timestamp() * 1000) | int -%}
{%- set age = ((time / 1000) | as_datetime | time_since(precision=2) | string).split(' ') -%}
{%- set mac = _kio_mac(topic, time, text) | string -%}
{%- if mac and age | length == 2 and age[1] in ['second', 'seconds'] and age[0] | int(99) < 5 -%}{{- {'p': text, 't': time, 's': mac} | to_json -}}{%- endif -%}
{%- endmacro -%}

{#- "yes" if a tablet has signed this message, not longer ago than the given seconds (0: whenever), otherwise "no". -#}
{%- macro kio_valid(topic, payload, seconds=60) -%}
{%- set text = payload | string -%}
{%- set data = text | from_json(default={}) -%}
{%- set time = data.t | default(0) if data is mapping else 0 -%}
{%- set mac = _kio_mac(topic, time, text[:-72]) | string -%}
{%- set recent = time is number and (not seconds or ((now().timestamp() * 1000 - time) | abs) < seconds * 1000) -%}
{{- 'yes' if mac and recent and text[-72:] == ',"s":"' ~ mac ~ '"}' else 'no' -}}
{%- endmacro -%}
""".trimStart()
}
