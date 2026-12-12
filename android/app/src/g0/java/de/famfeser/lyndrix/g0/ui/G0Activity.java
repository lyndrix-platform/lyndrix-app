package de.famfeser.lyndrix.g0.ui;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import de.famfeser.lyndrix.g0.G0Store;
import de.famfeser.lyndrix.g0.items.G0Item;
import de.famfeser.lyndrix.g0.items.G0Items;
import de.famfeser.lyndrix.g0.push.PushLog;
import de.famfeser.lyndrix.g0.push.PushPrefs;
import de.famfeser.lyndrix.g0.report.ItemRecord;
import de.famfeser.lyndrix.g0.report.ReportWriter;
import de.famfeser.lyndrix.g0.report.Suggestions;
import de.famfeser.lyndrix.g0.report.Verdict;
import java.io.File;
import java.io.IOException;

/** Start screen of the g0 flavor: the list of G0 items with their recorded results, and the report export. */
public class G0Activity extends AppCompatActivity {

    private LinearLayout list;
    private TextView exportInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // G0-4f/G0-14: this launcher activity stands in for the shell; starting it over the keyguard is recorded.
        de.famfeser.lyndrix.g0.assist.AssistPrefs.onShellStart(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Views.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);

        root.addView(Views.text(this, "Lyndrix G0 device tests", 22, true));
        root.addView(Views.text(this, "Real-device checks for the Lyndrix phone app. Nothing here talks to a "
                + "server; results stay on this phone until you export them.", 13, false));
        root.addView(Views.button(this, "Export report (JSON + Markdown) and share", v -> export()),
                Views.matchWrap(this, 12));
        exportInfo = Views.text(this, "", 12, false);
        root.addView(exportInfo);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list, Views.matchWrap(this, 8));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        PushLog.watchScreen(this);
        PushPrefs.get(this).appOpened();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        G0Store store = G0Store.get(this);
        for (G0Item item : G0Items.all()) {
            ItemRecord r = store.record(item.id());
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            int p = Views.dp(this, 10);
            row.setPadding(p, p, p, p);
            row.setBackgroundColor(Color.argb(24, 128, 128, 128));
            row.addView(Views.text(this, item.id() + "  " + item.title(), 16, true));
            String when = r.timestampMillis() > 0 ? "  " + ReportWriter.iso(r.timestampMillis()) : "";
            row.addView(Views.text(this, "Result: " + Suggestions.describe(r)
                    + (r.verdict() == Verdict.NOT_IN_BUILD ? "" : "  (" + r.measurements().size() + " measurements)")
                    + when, 13, false));
            row.setOnClickListener(v -> startActivity(new Intent(this, ItemActivity.class)
                    .putExtra(ItemActivity.EXTRA_ITEM, item.id())));
            list.addView(row, Views.matchWrap(this, 8));
        }
    }

    private void export() {
        try {
            File[] files = ReportExporter.write(this);
            exportInfo.setText("Written: " + files[0].getName() + " and " + files[1].getName()
                    + "\nin the app's private files folder (g0-reports).");
            ReportExporter.share(this, files);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
