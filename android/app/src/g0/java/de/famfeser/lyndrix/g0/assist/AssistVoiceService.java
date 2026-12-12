package de.famfeser.lyndrix.g0.assist;

import android.service.voice.VoiceInteractionService;
import android.service.voice.VoiceInteractionSession;

/**
 * The voice-interaction service of the target variant (design 11.3): it ships disabled in the manifest and is enabled
 * at run time. It asks the platform not to hand over screen content: {@code setDisabledShowContext(SHOW_WITH_ASSIST |
 * SHOW_WITH_SCREENSHOT)}, so the session never receives it (and it ignores the callbacks anyway). It does nothing else.
 */
public class AssistVoiceService extends VoiceInteractionService {

    @Override
    public void onReady() {
        super.onReady();
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST | VoiceInteractionSession.SHOW_WITH_SCREENSHOT);
        AssistPrefs.get(this).trialPutIfArmed("disabled_show_context", String.valueOf(getDisabledShowContext()));
    }
}
