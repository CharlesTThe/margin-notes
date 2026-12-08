package app.margin.capture

import android.service.voice.VoiceInteractionService

/** The assistant Android binds while Margin is the digital assistant app. The work happens in [CaptureSession]. */
class MarginAssistantService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        instance = this
    }

    override fun onShutdown() {
        instance = null
        super.onShutdown()
    }

    companion object {
        /**
         * Set while Android has Margin bound as the assistant, null otherwise. CaptureSession uses it to ask for a fresh
         * screenshot for each later note; ShareActivity uses it to open the bar with a shared link.
         */
        @Volatile var instance: MarginAssistantService? = null
    }
}
