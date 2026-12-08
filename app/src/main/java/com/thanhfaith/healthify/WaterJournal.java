package com.thanhfaith.healthify;

import android.app.AlertDialog;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import java.util.List;

import static com.thanhfaith.healthify.JournalDatabase.WaterEntry;

final class WaterJournal {
    private static final int QUICK_VOLUME_ML = 250;

    private final MainActivity activity;
    private final JournalScreen journal;
    private final JournalDatabase.WaterDao dao;
    private final String uid;
    private final View card;
    private final Button quickAdd;
    private final Button customAdd;
    private String displayedDay;

    WaterJournal(MainActivity activity, JournalScreen journal, JournalDatabase.WaterDao dao,
                 String uid) {
        this.activity = activity;
        this.journal = journal;
        this.dao = dao;
        this.uid = uid;
        card = activity.findViewById(R.id.journal_water);
        quickAdd = card.findViewById(R.id.water_quick_add);
        customAdd = card.findViewById(R.id.water_custom_add);
        quickAdd.setText(activity.getString(R.string.water_quick_add, QUICK_VOLUME_ML));
        quickAdd.setContentDescription(
                activity.getString(R.string.water_quick_add_description, QUICK_VOLUME_ML));
        ViewCompat.setAccessibilityHeading(card.findViewById(R.id.water_heading), true);
    }

    Day read(String day) {
        return Boolean.TRUE.equals(dao.enabled(uid)) ? new Day(day, dao.entries(uid, day)) : null;
    }

    void prepareForDay(String day) {
        if (!day.equals(displayedDay)) {
            render(null);
        }
    }

    void render(Day day) {
        displayedDay = day == null ? null : day.key;
        card.setVisibility(day == null ? View.GONE : View.VISIBLE);
        if (day == null) {
            return;
        }
        LinearLayout items = card.findViewById(R.id.water_entries);
        items.removeAllViews();
        long total = 0;
        for (WaterEntry entry : day.entries) {
            total += entry.milliliters;
            View row = activity.getLayoutInflater().inflate(R.layout.water_entry_row, items, false);
            String volume = activity.getString(R.string.water_volume, entry.milliliters);
            ((TextView) row.findViewById(R.id.water_entry_volume)).setText(volume);
            View edit = row.findViewById(R.id.water_entry_edit);
            edit.setContentDescription(activity.getString(R.string.water_edit_description, volume));
            edit.setOnClickListener(view -> showEditor(day.key, entry));
            View delete = row.findViewById(R.id.water_entry_delete);
            delete.setContentDescription(activity.getString(R.string.water_delete_description, volume));
            delete.setOnClickListener(view -> confirmDelete(entry, volume));
            items.addView(row);
        }
        ((TextView) card.findViewById(R.id.water_total))
                .setText(activity.getString(R.string.water_volume, total));
        quickAdd.setOnClickListener(view ->
                journal.writeQuickly(view, () -> insert(day.key, QUICK_VOLUME_ML)));
        customAdd.setOnClickListener(view -> showEditor(day.key, null));
    }

    private void showEditor(String day, WaterEntry entry) {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_water, null);
        EditText input = form.findViewById(R.id.water_input);
        if (entry != null) {
            input.setText(String.valueOf(entry.milliliters));
        }
        AlertDialog editor = journal.showDialog(new AlertDialog.Builder(activity)
                .setTitle(entry == null ? R.string.water_add_title : R.string.water_edit_title)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null));
        Button save = editor.getButton(AlertDialog.BUTTON_POSITIVE);
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            if (save.isEnabled()) {
                save.performClick();
            }
            return true;
        });
        save.setOnClickListener(view -> {
            int amount = JournalScreen.readQuantity(input);
            if (amount <= 0) {
                input.requestFocus();
                input.setError(activity.getString(R.string.water_volume_invalid));
                return;
            }
            journal.write(editor, () -> {
                if (entry == null) {
                    insert(day, amount);
                } else {
                    dao.edit(uid, entry.id, amount);
                }
            });
        });
    }

    private void confirmDelete(WaterEntry entry, String volume) {
        AlertDialog dialog = journal.showDialog(new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.water_delete_message, volume))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> journal.write(dialog, () -> dao.delete(uid, entry.id)));
    }

    private void insert(String day, int milliliters) {
        WaterEntry entry = new WaterEntry();
        entry.uid = uid;
        entry.day = day;
        entry.milliliters = milliliters;
        dao.insert(entry);
    }

    record Day(String key, List<WaterEntry> entries) {}
}
