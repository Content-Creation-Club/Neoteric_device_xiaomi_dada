// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import me.sandai.scheduling.ui.SchedulingActivity;

public final class MainActivity extends SchedulingActivity {
    private View modeRow;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout content = findViewById(R.id.content_container);
        modeRow = getLayoutInflater().inflate(R.layout.scheduling_mode, content, false);
        modeRow.setVisibility(View.GONE);
        content.addView(modeRow, 0);
    }

    @Override protected void onServiceState(Object source, Bundle state) {
        super.onServiceState(source, state);
        modeRow.setVisibility(state == null ? View.GONE : View.VISIBLE);
        if (state == null) return;
        int mode = state.getInt("mode");
        String[] labels = new String[state.getInt("modeCount")];
        labels[0] = getString(R.string.mode_off);
        labels[1] = getString(R.string.mode_categories);
        if (labels.length > 2) labels[2] = getString(R.string.mode_scenarios);
        if (labels.length > 3) labels[3] = getString(R.string.mode_performance);
        TextView title = modeRow.findViewById(R.id.current_mode);
        TextView summary = modeRow.findViewById(R.id.mode_summary);
        title.setText(labels[mode]);
        summary.setText(mode != 0 && !state.getBoolean("restorable") ? R.string.node_unavailable
                : mode == 3 ? R.string.thermal_performance_summary : R.string.mode_summary);
        modeRow.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.mode_title)
                .setSingleChoiceItems(labels, mode, (dialog, selected) -> {
                    dialog.dismiss();
                    if (selected == mode) return;
                    ((LocalClient) mClient).setMode(selected, success -> {
                        if (!success) Toast.makeText(this, R.string.save_failed,
                                Toast.LENGTH_SHORT).show();
                        mClient.refresh();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }
}
