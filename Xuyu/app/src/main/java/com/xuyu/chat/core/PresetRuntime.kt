package com.xuyu.chat.core

import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.RegexScript

/**
 * Merges plugin data attached to the active SillyTavern preset and the character card.
 *
 * Execution order mirrors SillyTavern's regex extension: preset scripts run before scoped (card) scripts.
 * Scripts with the same id are kept once.
 */
object PresetRuntime {
    fun regexScripts(preset: ChatPreset?, character: Character): List<RegexScript> {
        val presetScripts = StPreset.parse(preset?.stPresetJson)?.regexScripts.orEmpty()
        return (presetScripts + character.regexScripts).distinctBy { it.id }
    }

    fun scripts(preset: ChatPreset?, character: Character): List<CardScript> {
        val presetScripts = StPreset.parse(preset?.stPresetJson)?.scripts.orEmpty()
        return (presetScripts + character.cardScripts).distinctBy { it.id }
    }
}