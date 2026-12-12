package de.famfeser.lyndrix.g0.items;

/**
 * Variant B of the notification target: the same screen, but its manifest entry allows it to show over
 * the keyguard and to turn the screen on. Comparing A and B on a locked phone shows what the user sees
 * and must do in each case.
 */
public class PresencePromptLockedActivity extends PresencePromptActivity {

    @Override
    String variant() {
        return "B";
    }
}
