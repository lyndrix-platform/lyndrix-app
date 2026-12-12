package de.famfeser.lyndrix.g0.assist;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.service.voice.VoiceInteractionService;

/**
 * The assistant components of the g0 build and what the system says about them. All five ship disabled in the manifest
 * (design 11.3, target variant A): the voice-interaction service with its session service and a recognition-service
 * stub, a second voice-interaction service whose XML has no recognitionService (G0-4d), and the ASSIST activity.
 * {@link #restoreAll} puts everything back; it never selects or deselects an assistant.
 */
public final class AssistComponents {

    private AssistComponents() {
    }

    public static ComponentName voice(Context c) {
        return new ComponentName(c, AssistVoiceService.class);
    }

    public static ComponentName voiceNoRecognition(Context c) {
        return new ComponentName(c, AssistVoiceNoRecogService.class);
    }

    public static ComponentName session(Context c) {
        return new ComponentName(c, AssistSessionService.class);
    }

    public static ComponentName recognition(Context c) {
        return new ComponentName(c, AssistRecognitionService.class);
    }

    public static ComponentName entry(Context c) {
        return new ComponentName(c, AssistEntryActivity.class);
    }

    public static ComponentName[] all(Context c) {
        return new ComponentName[] {voice(c), voiceNoRecognition(c), session(c), recognition(c), entry(c)};
    }

    /** The full set of the design's target variant: service, session service, recognition stub and ASSIST activity. */
    public static ComponentName[] fullSet(Context c) {
        return new ComponentName[] {voice(c), session(c), recognition(c), entry(c)};
    }

    /** G0-4d: the same without the recognition service and without the activity (it would qualify on its own). */
    public static ComponentName[] withoutRecognition(Context c) {
        return new ComponentName[] {voiceNoRecognition(c), session(c)};
    }

    /** Enables exactly the given components and disables every other one, without killing the app. */
    public static void setExactly(Context c, ComponentName[] enabled) {
        PackageManager pm = c.getPackageManager();
        for (ComponentName cn : all(c)) {
            boolean on = false;
            for (ComponentName e : enabled) {
                on |= e.equals(cn);
            }
            pm.setComponentEnabledSetting(cn, on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    /** Back to the manifest state (disabled): the explicit setting is removed, not just overridden. */
    public static void restoreAll(Context c) {
        PackageManager pm = c.getPackageManager();
        for (ComponentName cn : all(c)) {
            pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
        }
    }

    /** True if the component is enabled now. The manifest default of every component here is disabled. */
    public static boolean isEnabled(Context c, ComponentName cn) {
        return c.getPackageManager().getComponentEnabledSetting(cn) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    public static boolean allOff(Context c) {
        for (ComponentName cn : all(c)) {
            if (isEnabled(c, cn)) {
                return false;
            }
        }
        return true;
    }

    /** Whether the enabled set is exactly {@code expected} and nothing else (read back from the package manager). */
    public static boolean readsBackAs(Context c, ComponentName[] expected) {
        for (ComponentName cn : all(c)) {
            boolean want = false;
            for (ComponentName e : expected) {
                want |= e.equals(cn);
            }
            if (want != isEnabled(c, cn)) {
                return false;
            }
        }
        return true;
    }

    /** Component states as text for the report: short class names with on or off. */
    public static String describe(Context c) {
        StringBuilder sb = new StringBuilder();
        for (ComponentName cn : all(c)) {
            sb.append(sb.length() == 0 ? "" : ", ").append(cn.getShortClassName().replaceFirst("^.*\\.", ""))
                    .append('=').append(isEnabled(c, cn) ? "on" : "off");
        }
        return sb.toString();
    }

    /** Whether the package manager resolves the voice-interaction service intent to this app (enabled services only). */
    public static boolean pmResolvesVoiceService(Context c) {
        Intent i = new Intent("android.service.voice.VoiceInteractionService").setPackage(c.getPackageName());
        return !c.getPackageManager().queryIntentServices(i, 0).isEmpty();
    }

    public static long lastUpdateTime(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    public static long bootCount(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), "boot_count", -1);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** What the system says about the assistant selection; see {@link #holding()}. */
    public static final class SystemState {
        public String roleAvailable = "n/a";
        public String roleHeld = "n/a";
        public boolean activeFull;
        public boolean activeNoRecognition;
        public String assistantSetting = "unreadable";
        public String voiceInteractionSetting = "unreadable";
        /** The raw "package/class" of the selected assistant; for the screen only. */
        public String assistantRaw = "";

        /** The app counts as the selected assistant if the role, the active service or either setting says so. */
        public boolean holding() {
            return "true".equals(roleHeld) || activeFull || activeNoRecognition || "own".equals(assistantSetting)
                    || "own".equals(voiceInteractionSetting);
        }
    }

    public static SystemState read(Context c) {
        SystemState s = new SystemState();
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = (RoleManager) c.getSystemService(Context.ROLE_SERVICE);
            if (rm != null) {
                s.roleAvailable = String.valueOf(rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT));
                s.roleHeld = String.valueOf(rm.isRoleHeld(RoleManager.ROLE_ASSISTANT));
            }
        }
        try {
            s.activeFull = VoiceInteractionService.isActiveService(c, voice(c));
            s.activeNoRecognition = VoiceInteractionService.isActiveService(c, voiceNoRecognition(c));
        } catch (RuntimeException ignored) {
            // the system refused the question: both stay false, the settings below still speak
        }
        String assistant = secure(c, "assistant");
        s.assistantRaw = assistant == null ? "" : assistant;
        s.assistantSetting = classify(c, assistant);
        s.voiceInteractionSetting = classify(c, secure(c, "voice_interaction_service"));
        return s;
    }

    private static String secure(Context c, String key) {
        try {
            return Settings.Secure.getString(c.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String classify(Context c, String raw) {
        if (raw == null) {
            return "unreadable";
        }
        if (raw.isEmpty()) {
            return "empty";
        }
        return raw.startsWith(c.getPackageName() + "/") ? "own" : "other";
    }
}
