package com.example.voice

import com.example.shapes.ShapeType

sealed interface VoiceAction {
    data class MorphShape(val shapeType: ShapeType, val customText: String? = null) : VoiceAction
    data object Disperse : VoiceAction
    data object ResetBrain : VoiceAction
    data class Unrecognized(val transcript: String) : VoiceAction
}

object VoiceCommandParser {

    fun parse(rawTranscript: String): VoiceAction {
        val text = rawTranscript.trim()
        if (text.isEmpty()) return VoiceAction.Unrecognized(rawTranscript)
        val lower = text.lowercase()

        if ("disperse" in lower || "explode" in lower || "scatter" in lower) {
            return VoiceAction.Disperse
        }
        if ("return to brain" in lower || "default brain" in lower || "reset" in lower) {
            return VoiceAction.ResetBrain
        }
        if ("brain" in lower) {
            return VoiceAction.MorphShape(ShapeType.BRAIN)
        }
        if ("sphere" in lower || "globe" in lower) {
            return VoiceAction.MorphShape(ShapeType.SPHERE)
        }
        if ("torus" in lower || "ring" in lower || "donut" in lower) {
            return VoiceAction.MorphShape(ShapeType.TORUS)
        }
        if ("dna" in lower || "helix" in lower) {
            return VoiceAction.MorphShape(ShapeType.DNA_HELIX)
        }
        if ("face" in lower || "head" in lower) {
            return VoiceAction.MorphShape(ShapeType.HUMAN_FACE)
        }
        if ("spiral" in lower || "vortex" in lower) {
            return VoiceAction.MorphShape(ShapeType.SPIRAL)
        }
        if ("galaxy" in lower || "stars" in lower || "nebula" in lower) {
            return VoiceAction.MorphShape(ShapeType.GALAXY)
        }
        if ("text" in lower || "write" in lower) {
            return VoiceAction.MorphShape(ShapeType.TEXT_3D, parseCustomWords(text, lower))
        }
        return VoiceAction.Unrecognized(text)
    }

    private fun parseCustomWords(original: String, lower: String): String? {
        val triggers = arrayOf("show text ", "create text ", "write text ", "write ", "text ")
        for (trigger in triggers) {
            val pos = lower.indexOf(trigger)
            if (pos >= 0) {
                val tail = original.substring(pos + trigger.length).trim()
                if (tail.isNotEmpty()) return tail
            }
        }
        return null
    }
}
