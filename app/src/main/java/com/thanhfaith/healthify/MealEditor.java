package com.thanhfaith.healthify;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;

import com.thanhfaith.healthify.JournalDatabase.Dish;
import com.thanhfaith.healthify.JournalDatabase.JournalDao;
import com.thanhfaith.healthify.JournalDatabase.Meal;
import com.thanhfaith.healthify.JournalDatabase.MealTemplate;
import com.thanhfaith.healthify.JournalDatabase.TemplateItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

final class MealEditor {
    private static final int[] NUTRIENT_FIELDS = {R.id.dish_carb, R.id.dish_protein, R.id.dish_fat};
    private final MainActivity activity;
    private final JournalScreen journal;
    private final JournalDao dao;
    private final String uid;

    MealEditor(MainActivity activity, JournalScreen journal, JournalDao dao, String uid) {
        this.activity = activity;
        this.journal = journal;
        this.dao = dao;
        this.uid = uid;
    }

    void add(String day, MealCategory category) {
        new Form(0, day, category, Collections.emptyList(), false).show();
    }

    void reviewEstimate(String day, List<Dish> dishes) {
        if (dishes.isEmpty()) {
            add(day, null);
        } else {
            new Form(0, day, null, dishes, true).show();
        }
    }

    void edit(View source, Meal meal, MealCategory category) {
        loadDishes(source, meal.id, dishes ->
                new Form(meal.id, meal.day, category, dishes, false).show());
    }

    void detail(View source, Meal meal) {
        loadDishes(source, meal.id, dishes -> {
            View content = activity.getLayoutInflater().inflate(R.layout.dialog_meal_detail, null);
            LinearLayout items = content.findViewById(R.id.meal_detail_content);
            ((TextView) content.findViewById(R.id.detail_meal_total)).setText(totalLabel(meal.calories));
            for (Dish dish : dishes) {
                addDishDetail(items, dish);
            }
            journal.showDialog(new AlertDialog.Builder(activity)
                    .setTitle(R.string.meal_detail_title).setView(content)
                    .setNegativeButton(R.string.meal_close_detail, null)
                    .setPositiveButton(R.string.meal_save_template,
                            (dialog, which) -> nameTemplate(meal)));
        });
    }

    private void addDishDetail(LinearLayout items, Dish dish) {
        View view = activity.getLayoutInflater().inflate(R.layout.meal_dish_detail, items, false);
        TextView title = view.findViewById(R.id.detail_dish_name);
        title.setText(dish.name);
        ViewCompat.setAccessibilityHeading(title, true);
        ((TextView) view.findViewById(R.id.detail_dish_portion)).setText(
                activity.getString(R.string.meal_details, dish.portion, dish.calories));
        ((TextView) view.findViewById(R.id.detail_dish_nutrition)).setText(
                activity.getString(R.string.meal_nutrition_detail, gramsLabel(dish.carbMg),
                        gramsLabel(dish.proteinMg), gramsLabel(dish.fatMg)));
        items.addView(view);
    }

    private void nameTemplate(Meal meal) {
        View content = activity.getLayoutInflater().inflate(R.layout.dialog_meal_template_name, null);
        EditText field = content.findViewById(R.id.template_name);
        field.setText(meal.name);
        AlertDialog dialog = journal.showDialog(new AlertDialog.Builder(activity)
                .setTitle(R.string.meal_save_template).setView(content)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = field.getText().toString().trim();
            if (name.isEmpty()) {
                field.setError(activity.getString(R.string.required));
                return;
            }
            journal.write(dialog, () -> dao.saveTemplate(uid, meal.id, name), () ->
                    Toast.makeText(activity, R.string.meal_template_saved, Toast.LENGTH_SHORT).show());
        });
    }

    void chooseTemplate(View source, String day) {
        load(source, () -> dao.templates(uid), templates -> {
            AlertDialog.Builder picker = new AlertDialog.Builder(activity).setTitle(R.string.meal_templates);
            if (templates.isEmpty()) {
                journal.showDialog(picker.setMessage(R.string.meal_templates_empty)
                        .setPositiveButton(R.string.meal_close_detail, null));
                return;
            }
            CharSequence[] labels = new CharSequence[templates.size()];
            for (int i = 0; i < templates.size(); i++) {
                labels[i] = templates.get(i).name;
            }
            journal.showDialog(picker.setNegativeButton(R.string.cancel, null)
                    .setItems(labels, (dialog, selection) ->
                            openTemplate(source, day, templates.get(selection))));
        });
    }

    private void openTemplate(View source, String day, MealTemplate template) {
        load(source, () -> dao.templateItems(uid, template.id), items -> {
            if (items.isEmpty()) {
                chooseTemplate(source, day);
                return;
            }
            View content = activity.getLayoutInflater().inflate(R.layout.dialog_meal_detail, null);
            LinearLayout rows = content.findViewById(R.id.meal_detail_content);
            long calories = 0;
            List<Dish> dishes = new ArrayList<>(items.size());
            for (TemplateItem item : items) {
                dishes.add(item.dish);
                calories += item.dish.calories;
            }
            ((TextView) content.findViewById(R.id.detail_meal_total)).setText(totalLabel(calories));
            AlertDialog detail = journal.showDialog(new AlertDialog.Builder(activity)
                    .setTitle(template.name)
                    .setView(content)
                    .setNegativeButton(R.string.back, (dialog, which) -> chooseTemplate(source, day))
                    .setNeutralButton(R.string.meal_template_delete, (dialog, which) ->
                            confirmTemplateDeletion(source, day, template, null, false))
                    .setPositiveButton(R.string.meal_template_use, (dialog, which) ->
                            new Form(0, day, null, dishes, false).show()));
            for (TemplateItem item : items) {
                addDishDetail(rows, item.dish);
                Button delete = (Button) activity.getLayoutInflater().inflate(
                        R.layout.delete_template_dish_button, rows, false);
                delete.setContentDescription(activity.getString(
                        R.string.meal_template_item_delete_description, item.dish.name));
                delete.setOnClickListener(view -> {
                    detail.dismiss();
                    confirmTemplateDeletion(source, day, template, item, items.size() == 1);
                });
                rows.addView(delete);
            }
        });
    }

    private void confirmTemplateDeletion(View source, String day, MealTemplate template,
                                         TemplateItem item, boolean lastItem) {
        String message;
        if (item == null) {
            message = activity.getString(R.string.meal_template_delete_confirm, template.name);
        } else {
            message = activity.getString(lastItem ? R.string.meal_template_last_item_delete_confirm
                    : R.string.meal_template_item_delete_confirm, item.dish.name);
        }
        AlertDialog confirmation = journal.showDialog(new AlertDialog.Builder(activity)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, (dialog, which) -> openTemplate(source, day, template))
                .setOnCancelListener(dialog -> openTemplate(source, day, template))
                .setPositiveButton(R.string.delete, null));
        confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (item == null) {
                journal.write(confirmation, () -> dao.deleteTemplate(uid, template.id),
                        () -> chooseTemplate(source, day));
            } else {
                journal.write(confirmation, () -> dao.removeTemplateItem(uid, template.id, item.id),
                        () -> openTemplate(source, day, template));
            }
        });
    }

    private void loadDishes(View source, long id, Loaded<List<Dish>> render) {
        load(source, () -> requireDishes(dao.dishes(uid, id)), render);
    }

    private static List<Dish> requireDishes(List<Dish> dishes) {
        if (dishes.isEmpty()) {
            throw new IllegalStateException("Meal has no dishes");
        }
        return dishes;
    }

    private interface Loaded<T> {
        void render(T data);
    }

    private <T> void load(View source, Callable<T> query, Loaded<T> render) {
        if (!journal.active() || !source.isEnabled()) {
            return;
        }
        source.setEnabled(false);
        JournalDatabase.IO.execute(() -> {
            try {
                T data = query.call();
                activity.runOnUiThread(() -> {
                    source.setEnabled(true);
                    if (journal.active() && source.isAttachedToWindow() && !journal.hasOpenDialog()) {
                        render.render(data);
                    }
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    source.setEnabled(true);
                    if (journal.active()) {
                        Toast.makeText(activity, R.string.meal_read_error, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private String totalLabel(long calories) {
        return activity.getString(R.string.meal_total, activity.getString(R.string.journal_total, calories));
    }

    private String gramsLabel(Long mg) {
        return mg == null ? activity.getString(R.string.meal_nutrition_missing)
                : activity.getString(R.string.meal_nutrition_grams, formatGrams(mg));
    }

    private static String formatGrams(long mg) {
        return BigDecimal.valueOf(mg, 3).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static void showNutrition(View item, boolean visible) {
        item.findViewById(R.id.dish_nutrition).setVisibility(visible ? View.VISIBLE : View.GONE);
        ((Button) item.findViewById(R.id.toggle_dish_nutrition)).setText(
                visible ? R.string.meal_hide_nutrition : R.string.meal_show_nutrition);
    }

    private final class Form {
        private final long id;
        private final ScrollView content;
        private final LinearLayout items;
        private final Spinner category;
        private final TextView categoryError;
        private final Button day;
        private final List<MealCategory> categories = new ArrayList<>();
        private final boolean estimate;
        private final TextWatcher changeTotal = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) { updateTotal(); }
        };

        @SuppressLint("InflateParams") // The dialog supplies the parent when Form.show() sets the content.
        Form(long id, String initialDay, MealCategory initialCategory, List<Dish> dishes, boolean estimate) {
            this.id = id;
            this.estimate = estimate;
            content = (ScrollView) activity.getLayoutInflater().inflate(R.layout.dialog_meal, null);
            items = content.findViewById(R.id.form_dishes);
            category = content.findViewById(R.id.form_category);
            categoryError = content.findViewById(R.id.form_category_error);
            day = content.findViewById(R.id.form_day);
            journal.bindDateField(day, initialDay);
            configureCategories(initialCategory);
            if (dishes.isEmpty()) {
                addDish(new Dish(), false, false);
            } else {
                for (Dish dish : dishes) {
                    addDish(dish, true, estimate);
                }
            }
            updateRows();
            content.findViewById(R.id.form_add_dish).setOnClickListener(view -> {
                View item = addDish(new Dish(), false, false);
                updateRows();
                content.post(() -> content.smoothScrollTo(0, items.getTop() + item.getTop()));
            });
        }

        void show() {
            int title = estimate ? R.string.review_estimate
                    : id == 0 ? R.string.add_meal : R.string.edit_meal;
            AlertDialog dialog = journal.showDialog(new AlertDialog.Builder(activity)
                    .setTitle(title).setView(content).setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.save, null));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> submit(dialog));
        }

        private void configureCategories(MealCategory initial) {
            List<String> labels = new ArrayList<>();
            if (initial == null) {
                categories.add(null);
                labels.add(activity.getString(R.string.meal_category_prompt));
            }
            for (MealCategory option : MealCategory.values()) {
                if (option != MealCategory.UNCLASSIFIED || option == initial) {
                    categories.add(option);
                    labels.add(activity.getString(option.label));
                }
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            category.setAdapter(adapter);
            category.setSelection(categories.indexOf(initial));
            category.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    if (categories.get(position) != null) {
                        categoryError.setVisibility(View.GONE);
                    }
                }

                @Override public void onNothingSelected(AdapterView<?> parent) {}
            });
        }

        private View addDish(Dish dish, boolean prefilled, boolean fromEstimate) {
            View item = activity.getLayoutInflater().inflate(R.layout.meal_dish_fields, items, false);
            ViewCompat.setAccessibilityHeading(item.findViewById(R.id.dish_heading), true);
            ((EditText) item.findViewById(R.id.form_name)).setText(dish.name);
            ((EditText) item.findViewById(R.id.form_portion)).setText(dish.portion);
            EditText calories = item.findViewById(R.id.form_calories);
            if (prefilled) {
                calories.setText(String.valueOf(dish.calories));
            }
            if (fromEstimate) {
                ((TextView) item.findViewById(R.id.form_calories_label)).setText(R.string.estimated_calories);
            }
            calories.addTextChangedListener(changeTotal);
            Long[] values = {dish.carbMg, dish.proteinMg, dish.fatMg};
            for (int i = 0; i < NUTRIENT_FIELDS.length; i++) {
                EditText field = item.findViewById(NUTRIENT_FIELDS[i]);
                field.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
                field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                if (values[i] != null) {
                    field.setText(formatGrams(values[i]));
                }
            }
            showNutrition(item, dish.carbMg != null || dish.proteinMg != null || dish.fatMg != null);
            item.findViewById(R.id.toggle_dish_nutrition).setOnClickListener(view ->
                    showNutrition(item, item.findViewById(R.id.dish_nutrition).getVisibility() != View.VISIBLE));
            item.findViewById(R.id.remove_dish).setOnClickListener(view -> {
                items.removeView(item);
                updateRows();
            });
            items.addView(item);
            return item;
        }

        private void updateRows() {
            for (int i = 0; i < items.getChildCount(); i++) {
                View item = items.getChildAt(i);
                ((TextView) item.findViewById(R.id.dish_heading)).setText(
                        activity.getString(R.string.meal_dish_heading, i + 1));
                View remove = item.findViewById(R.id.remove_dish);
                remove.setContentDescription(activity.getString(R.string.meal_remove_dish_description, i + 1));
                remove.setVisibility(items.getChildCount() > 1 ? View.VISIBLE : View.GONE);
            }
            updateTotal();
        }

        private void updateTotal() {
            long total = 0;
            for (int i = 0; i < items.getChildCount(); i++) {
                EditText field = items.getChildAt(i).findViewById(R.id.form_calories);
                total += Math.max(0, JournalScreen.readQuantity(field));
            }
            ((TextView) content.findViewById(R.id.form_meal_total)).setText(totalLabel(total));
        }

        private void submit(AlertDialog dialog) {
            int position = category.getSelectedItemPosition();
            MealCategory selected = position >= 0 ? categories.get(position) : null;
            if (selected == null) {
                categoryError.setVisibility(View.VISIBLE);
                category.requestFocus();
                return;
            }
            List<Dish> dishes = new ArrayList<>(items.getChildCount());
            for (int i = 0; i < items.getChildCount(); i++) {
                Dish dish = readDish(items.getChildAt(i));
                if (dish == null) {
                    return;
                }
                dishes.add(dish);
            }
            Meal meal = new Meal();
            meal.id = id;
            meal.uid = uid;
            meal.day = (String) day.getTag();
            meal.category = selected.name();
            journal.write(dialog, () -> dao.saveMeal(meal, dishes));
        }

        private Dish readDish(View item) {
            EditText name = item.findViewById(R.id.form_name);
            EditText portion = item.findViewById(R.id.form_portion);
            EditText calories = item.findViewById(R.id.form_calories);
            Dish dish = new Dish();
            dish.name = name.getText().toString().trim();
            dish.portion = portion.getText().toString().trim();
            dish.calories = JournalScreen.readQuantity(calories);
            if (dish.name.isEmpty()) {
                markError(name, R.string.required);
                return null;
            }
            if (dish.portion.isEmpty()) {
                markError(portion, R.string.required);
                return null;
            }
            if (dish.calories < 0) {
                markError(calories, R.string.invalid_meal_calories);
                return null;
            }
            Long[] values = new Long[NUTRIENT_FIELDS.length];
            for (int i = 0; i < NUTRIENT_FIELDS.length; i++) {
                EditText field = item.findViewById(NUTRIENT_FIELDS[i]);
                String input = field.getText().toString().trim();
                if (input.isEmpty()) {
                    continue;
                }
                try {
                    BigDecimal grams = new BigDecimal(input.replace(',', '.'));
                    if (grams.scale() > 3 || grams.signum() < 0
                            || grams.compareTo(BigDecimal.valueOf(99_999)) > 0) {
                        throw new NumberFormatException();
                    }
                    values[i] = grams.movePointRight(3).longValueExact();
                } catch (NumberFormatException | ArithmeticException error) {
                    showNutrition(item, true);
                    markError(field, R.string.meal_nutrition_invalid);
                    return null;
                }
            }
            dish.carbMg = values[0];
            dish.proteinMg = values[1];
            dish.fatMg = values[2];
            return dish;
        }

        private void markError(EditText field, int message) {
            field.requestFocus();
            field.setError(activity.getString(message));
        }
    }
}
