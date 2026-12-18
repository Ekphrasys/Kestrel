package app.kestrel.core.control

import app.kestrel.core.Json
import java.time.DayOfWeek

/** Sauvegarde de [ControlState] en JSON (stockage local de l'app). */
object ControlCodec {

    fun encode(state: ControlState): String = write(
        mapOf(
            "settings" to settings(state.settings),
            "mode" to mode(state.mode),
            "pending" to state.pending?.let { mapOf("change" to change(it.change), "countdown" to countdown(it.countdown)) },
        ),
    )

    /** Relit un état ; un contenu illisible redonne l'état par défaut (protection active). */
    fun decode(json: String?): ControlState {
        if (json.isNullOrBlank()) return ControlState()
        return try {
            val root = Json.parse(json) as Map<*, *>
            ControlState(
                settings = readSettings(root["settings"] as Map<*, *>),
                mode = readMode(root["mode"] as Map<*, *>),
                pending = (root["pending"] as? Map<*, *>)?.let {
                    PendingRequest(readChange(it["change"] as Map<*, *>), readCountdown(it["countdown"] as Map<*, *>))
                },
            )
        } catch (e: Exception) {
            ControlState()
        }
    }

    // --- Écriture ---------------------------------------------------------------------------

    private fun settings(s: ControlSettings) = mapOf(
        "delay_ms" to s.delayMs,
        "slots" to schedule(s.schedule),
        "f6b" to s.f6bEnabled,
        "toast" to s.toastEnabled,
        "code_hash" to s.codeHash,
        "onboarding_done" to s.onboardingDone,
    )

    private fun schedule(s: FreeSchedule) = s.slots.map(::slot)

    private fun slot(it: WeeklySlot) = mapOf("day" to it.day.value, "start" to it.startMinute, "end" to it.endMinute)

    private fun countdown(c: Countdown) =
        mapOf("remaining_ms" to c.remainingMs, "boot" to c.bootCount, "anchor_ms" to c.anchorElapsedMs)

    private fun mode(m: Mode): Map<String, Any?> = when (m) {
        Mode.Active -> mapOf("type" to "active")
        Mode.AwaitingChoice -> mapOf("type" to "awaiting_choice")
        Mode.Disabled -> mapOf("type" to "disabled")
        is Mode.Paused -> mapOf("type" to "paused", "countdown" to countdown(m.countdown))
    }

    private fun change(c: Change): Map<String, Any?> = when (c) {
        Change.Disable -> mapOf("type" to "disable")
        is Change.ReplaceSlot -> mapOf("type" to "slot", "old" to c.old?.let(::slot), "new" to c.new?.let(::slot))
        is Change.SetF6b -> mapOf("type" to "f6b", "enabled" to c.enabled)
        is Change.SetCode -> mapOf("type" to "code", "hash" to c.hash)
        is Change.SetDelay -> mapOf("type" to "delay", "delay_ms" to c.delayMs)
    }

    // --- Lecture ----------------------------------------------------------------------------

    private fun Any?.long(): Long = (this as Number).toLong()
    private fun Any?.int(): Int = (this as Number).toInt()

    private fun readSettings(m: Map<*, *>) = ControlSettings(
        delayMs = m["delay_ms"].long(),
        schedule = readSchedule(m["slots"] as List<*>),
        f6bEnabled = m["f6b"] as Boolean,
        toastEnabled = m["toast"] as Boolean,
        codeHash = m["code_hash"] as String?,
        onboardingDone = m["onboarding_done"] as Boolean,
    )

    private fun readSchedule(list: List<*>) = FreeSchedule(list.map { readSlot(it as Map<*, *>) })

    private fun readSlot(m: Map<*, *>) = WeeklySlot(DayOfWeek.of(m["day"].int()), m["start"].int(), m["end"].int())

    private fun readCountdown(m: Map<*, *>) =
        Countdown(m["remaining_ms"].long(), m["boot"].int(), m["anchor_ms"].long())

    private fun readMode(m: Map<*, *>): Mode = when (m["type"]) {
        "awaiting_choice" -> Mode.AwaitingChoice
        "disabled" -> Mode.Disabled
        "paused" -> Mode.Paused(readCountdown(m["countdown"] as Map<*, *>))
        else -> Mode.Active
    }

    private fun readChange(m: Map<*, *>): Change = when (m["type"]) {
        "disable" -> Change.Disable
        "slot" -> Change.ReplaceSlot((m["old"] as Map<*, *>?)?.let(::readSlot), (m["new"] as Map<*, *>?)?.let(::readSlot))
        "f6b" -> Change.SetF6b(m["enabled"] as Boolean)
        "code" -> Change.SetCode(m["hash"] as String?)
        "delay" -> Change.SetDelay(m["delay_ms"].long())
        else -> error("demande inconnue")
    }

    // --- JSON minimal en écriture -----------------------------------------------------------

    private fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    private fun append(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is Boolean, is Int, is Long -> sb.append(value.toString())
            is String -> {
                sb.append('"')
                for (c in value) {
                    when {
                        c == '"' -> sb.append("\\\"")
                        c == '\\' -> sb.append("\\\\")
                        c < ' ' -> sb.append("\\u%04x".format(c.code))
                        else -> sb.append(c)
                    }
                }
                sb.append('"')
            }
            is Map<*, *> -> {
                sb.append('{')
                value.entries.forEachIndexed { i, (k, v) ->
                    if (i > 0) sb.append(',')
                    append(sb, k.toString())
                    sb.append(':')
                    append(sb, v)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                value.forEachIndexed { i, v ->
                    if (i > 0) sb.append(',')
                    append(sb, v)
                }
                sb.append(']')
            }
            else -> error("type non pris en charge : ${value::class}")
        }
    }
}
