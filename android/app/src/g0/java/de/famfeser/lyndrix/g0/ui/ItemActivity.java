package de.famfeser.lyndrix.g0.ui;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.items.G0Item;
import de.famfeser.lyndrix.g0.items.G0Items;
import de.famfeser.lyndrix.g0.items.ItemHost;
import de.famfeser.lyndrix.g0.items.TestAction;
import de.famfeser.lyndrix.g0.push.PushLog;
import de.famfeser.lyndrix.g0.push.PushPrefs;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.Suggestions;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.util.List;

/** One G0 item: description, tester steps, test buttons, result, live measurements and the notes field. */
public class ItemActivity extends AppCompatActivity implements ItemHost {

    public static final String EXTRA_ITEM = "item";
    private static final long AUTO_REFRESH_MS = 3000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private G0Item item;
    private ItemRecord record;
    private G0Store store;
    private TextView statusView;
    private TextView measurementsView;
    private TextView resultView;
    private TextView suggestionView;
    private EditText notes;
    private ItemHost.PermissionResult pendingPermission;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                ItemHost.PermissionResult cb = pendingPermission;
                pendingPermission = null;
                if (cb != null) {
                    cb.onResult(granted);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = G0Store.get(this);
        item = G0Items.byId(getIntent().getStringExtra(EXTRA_ITEM));
        if (item == null) {
            finish();
            return;
        }
        record = store.record(item.id());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Views.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);

        root.addView(Views.text(this, item.id() + "  " + item.title(), 20, true));
        root.addView(Views.text(this, item.description(), 14, false), Views.matchWrap(this, 8));
        if (item.inBuild()) {
            root.addView(Views.text(this, "What to do", 16, true), Views.matchWrap(this, 12));
            root.addView(Views.text(this, item.steps(), 14, false));
            root.addView(Views.text(this, "What a pass does not prove", 16, true), Views.matchWrap(this, 12));
            root.addView(Views.text(this, item.limits(), 14, false));
            root.addView(Views.text(this, "Run", 16, true), Views.matchWrap(this, 12));
            for (TestAction a : item.actions()) {
                root.addView(Views.button(this, a.label(), v -> a.run(this)));
            }
            statusView = Views.text(this, "", 13, false);
            root.addView(statusView, Views.matchWrap(this, 4));

            if (item.hasVerdict()) {
                root.addView(Views.text(this, "Result", 16, true), Views.matchWrap(this, 12));
                resultView = Views.text(this, "", 14, false);
                root.addView(resultView);
                suggestionView = Views.text(this, "", 13, false);
                root.addView(suggestionView);
                LinearLayout choices = new LinearLayout(this);
                choices.setOrientation(LinearLayout.HORIZONTAL);
                choices.setGravity(Gravity.CENTER);
                for (Verdict v : new Verdict[] {Verdict.PASS, Verdict.FAIL, Verdict.CHANGED, Verdict.NOT_RUN}) {
                    Button b = Views.button(this, v.label(), x -> chooseVerdict(v));
                    choices.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                }
                root.addView(choices);
            } else {
                root.addView(Views.text(this, "Result", 16, true), Views.matchWrap(this, 12));
                root.addView(Views.text(this, "No pass rule: this item records a decision, which the supervisor takes. "
                        + "It has no measured result and no pass or fail.", 14, false));
            }

            root.addView(Views.text(this, "Measurements", 16, true), Views.matchWrap(this, 12));
            measurementsView = Views.mono(this, "");
            root.addView(measurementsView);
            root.addView(Views.button(this, "Clear measurements of this item (also resets the result)", v -> {
                record.clearMeasurements(System.currentTimeMillis());
                store.save(record);
                refresh();
            }), Views.matchWrap(this, 8));

            root.addView(Views.text(this, "Tester notes", 16, true), Views.matchWrap(this, 12));
            notes = new EditText(this);
            notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            notes.setMinLines(4);
            notes.setGravity(Gravity.TOP);
            notes.setHint("What you did, what you saw, anything odd");
            notes.setText(record.notes());
            root.addView(notes);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (item != null && measurementsView != null) {
                refresh();
                main.postDelayed(this, AUTO_REFRESH_MS);
            }
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        PushLog.watchScreen(this);
        PushPrefs.get(this).appOpened(); // the screen was on: the idle time of the push test starts again
        if (item != null && item.inBuild()) {
            refresh(); // the notification prompt may have written results while this screen was away
            if (item.autoRefresh()) {
                main.postDelayed(ticker, AUTO_REFRESH_MS); // push messages arrive while this screen is open
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(ticker);
        saveNotes();
    }

    private void saveNotes() {
        if (notes != null && !notes.getText().toString().equals(record.notes())) {
            record.setNotes(notes.getText().toString(), System.currentTimeMillis());
            store.save(record);
        }
    }

    private void chooseVerdict(Verdict v) {
        saveNotes();
        if (Suggestions.needsOverrideNote(record, v)) {
            // The measurements point elsewhere: allowed, but recorded as an override with a reason.
            askText(record.suggested() == null
                            ? "Override: no test has measured a result yet"
                            : "Override: the measurements suggest \"" + record.suggested().label() + "\"",
                    "Why do you set \"" + v.label() + "\" instead? (required)", text -> {
                        if (Suggestions.choose(record, v, text, System.currentTimeMillis())) {
                            store.save(record);
                            refresh();
                        }
                    });
            return;
        }
        Suggestions.choose(record, v, "", System.currentTimeMillis());
        store.save(record);
        refresh();
    }

    private void refresh() {
        if (resultView != null) {
            refreshResult();
        }
        StringBuilder sb = new StringBuilder();
        for (ItemRecord.Measurement m : record.measurements()) {
            sb.append(m.key).append(" = ").append(m.value).append('\n');
        }
        measurementsView.setText(sb.length() == 0 ? "(none yet)" : sb.toString());
    }

    private void refreshResult() {
        resultView.setText("Current: " + Suggestions.describe(record));
        StringBuilder why = new StringBuilder();
        if (record.suggested() != null) {
            why.append("Measured suggestion: ").append(record.suggested().label()).append(" (")
                    .append(record.suggestedBecause()).append(')');
        } else {
            why.append("No measured suggestion yet.");
        }
        if (Suggestions.overridesSuggestion(record)) {
            why.append("\nTester override (no measurement behind it), reason: ").append(record.overrideNote());
        }
        suggestionView.setText(why.toString());
    }

    // --- ItemHost --------------------------------------------------------------------------------

    @Override
    public Activity activity() {
        return this;
    }

    @Override
    public ItemRecord record() {
        return record;
    }

    private void onMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            main.post(r);
        }
    }

    @Override
    public void put(String key, String value) {
        onMain(() -> {
            record.put(key, value, System.currentTimeMillis());
            store.save(record);
            refresh();
        });
    }

    @Override
    public void putAll(List<ItemRecord.Measurement> measurements) {
        onMain(() -> {
            long now = System.currentTimeMillis();
            for (ItemRecord.Measurement m : measurements) {
                record.put(m.key, m.value, now);
            }
            store.save(record);
            refresh();
        });
    }

    @Override
    public void removePrefixes(String... prefixes) {
        onMain(() -> {
            long now = System.currentTimeMillis();
            for (String p : prefixes) {
                record.removePrefix(p, now);
            }
            store.save(record);
            refresh();
        });
    }

    @Override
    public void runOnMain(Runnable r) {
        onMain(r);
    }

    @Override
    public void commit() {
        onMain(() -> {
            store.save(record);
            refresh();
        });
    }

    @Override
    public void remove(String key) {
        onMain(() -> {
            record.remove(key);
            store.save(record);
            refresh();
        });
    }

    @Override
    public void resetSuggestion() {
        onMain(() -> {
            Suggestions.resetSuggestion(record, System.currentTimeMillis());
            store.save(record);
            refresh();
        });
    }

    @Override
    public void askText(String title, String hint, ItemHost.TextResult callback) {
        onMain(() -> {
            EditText input = new EditText(this);
            input.setHint(hint);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setMinLines(3);
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(input)
                    .setPositiveButton("Save", null)
                    .setNegativeButton("Cancel", null)
                    .create();
            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) {
                    input.setError("A reason is required");
                    return;
                }
                dialog.dismiss();
                callback.onText(text);
            }));
            dialog.show();
        });
    }

    @Override
    public void askYesNo(String title, String message, ItemHost.YesNoResult callback) {
        onMain(() -> new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("Yes", (d, w) -> callback.onAnswer(true))
                .setNegativeButton("No", (d, w) -> callback.onAnswer(false))
                .show());
    }

    @Override
    public void askChoice(String title, String message, String[] labels, ItemHost.ChoiceResult callback) {
        // The message and the answers sit in one custom view: AlertDialog hides the list when a message is set.
        onMain(() -> {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int pad = Views.dp(this, 16);
            box.setPadding(pad, pad, pad, 0);
            box.addView(Views.text(this, message, 14, false));
            AlertDialog[] holder = new AlertDialog[1];
            for (int i = 0; i < labels.length; i++) {
                int index = i;
                box.addView(Views.button(this, labels[i], v -> {
                    holder[0].dismiss();
                    callback.onChoice(index);
                }));
            }
            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            holder[0] = new AlertDialog.Builder(this).setTitle(title).setView(sv).setCancelable(false).create();
            holder[0].show();
        });
    }

    @Override
    public void status(String line) {
        onMain(() -> statusView.setText(line));
    }

    @Override
    public void suggest(Verdict verdict, String reasons) {
        onMain(() -> {
            Suggestions.apply(record, verdict, reasons, System.currentTimeMillis());
            store.save(record);
            refresh();
        });
    }

    @Override
    public void requestPermission(String permission, ItemHost.PermissionResult callback) {
        onMain(() -> {
            if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
                callback.onResult(true);
                return;
            }
            pendingPermission = callback;
            permissionLauncher.launch(permission);
        });
    }
}
