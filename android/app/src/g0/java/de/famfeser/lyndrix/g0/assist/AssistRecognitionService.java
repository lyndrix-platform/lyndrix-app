package de.famfeser.lyndrix.g0.assist;

import android.content.Intent;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/** The minimal recognition-service stub the platform wants next to a voice-interaction service. It recognises nothing. */
public class AssistRecognitionService extends RecognitionService {

    @Override
    protected void onStartListening(Intent recognizerIntent, Callback listener) {
        try {
            listener.error(SpeechRecognizer.ERROR_CLIENT);
        } catch (RemoteException ignored) {
            // the caller is gone
        }
    }

    @Override
    protected void onCancel(Callback listener) {
        // nothing runs
    }

    @Override
    protected void onStopListening(Callback listener) {
        // nothing runs
    }
}
