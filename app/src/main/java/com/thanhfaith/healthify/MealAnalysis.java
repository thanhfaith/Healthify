package com.thanhfaith.healthify;

import android.content.Intent;
import android.os.Bundle;

import androidx.core.content.IntentCompat;

import com.google.android.gms.tasks.Task;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.android.gms.tasks.Tasks;
import com.thanhfaith.healthify.JournalDatabase.Dish;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class MealAnalysis {
    private static final String REGION = "us-central1";
    private static final String RESULT = "meal_estimates";
    private static final int MAX_DISHES = 12;

    private MealAnalysis() {}

    static Task<List<Dish>> request(String input, boolean description) {
        if (!BuildConfig.USE_LOCAL_FUNCTIONS) {
            return CloudMealAnalysis.request(input, description);
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("version", 2);
        payload.put(description ? "description" : "image", input);
        FirebaseFunctions functions = FirebaseFunctions.getInstance(REGION);
        functions.useEmulator("127.0.0.1", 5001);
        return functions.getHttpsCallable("estimateMeal")
                .withTimeout(35, TimeUnit.SECONDS).call(payload)
                .onSuccessTask(result -> Tasks.forResult(parse(result.getData())));
    }

    static List<Dish> parse(Object data) {
        if (!(data instanceof Map<?, ?> response)) {
            throw new IllegalArgumentException("Invalid response");
        }
        if ("unrecognized".equals(response.get("status"))) {
            return Collections.emptyList();
        }
        if (!"ok".equals(response.get("status"))) {
            throw new IllegalArgumentException("Invalid status");
        }
        Object result = response.get("dishes");
        if (result == null && !response.containsKey("dishes")) {
            // The first version of the callable replies with the fields for a single dish.
            return Collections.singletonList(dish(response));
        }
        if (!(result instanceof List<?> items) || items.isEmpty() || items.size() > MAX_DISHES) {
            throw new IllegalArgumentException("Invalid dish list");
        }
        List<Dish> dishes = new ArrayList<>(items.size());
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> values)) {
                throw new IllegalArgumentException("Invalid dish");
            }
            dishes.add(dish(values));
        }
        return dishes;
    }

    private static Dish dish(Map<?, ?> data) {
        Dish dish = new Dish();
        dish.name = label(data.get("name"));
        dish.portion = label(data.get("portion"));
        dish.calories = (int) wholeNumber(data.get("calories"), 99_999);
        dish.carbMg = nutrient(data.get("carbMg"));
        dish.proteinMg = nutrient(data.get("proteinMg"));
        dish.fatMg = nutrient(data.get("fatMg"));
        return dish;
    }

    private static String label(Object value) {
        if (value instanceof String label) {
            String clean = label.trim();
            if (!clean.isEmpty() && clean.length() <= 120) {
                return clean;
            }
        }
        throw new IllegalArgumentException("Invalid label");
    }

    private static Long nutrient(Object value) {
        return value == null ? null : wholeNumber(value, 99_999_000);
    }

    private static long wholeNumber(Object value, long max) {
        if (value instanceof Number number) {
            double amount = number.doubleValue();
            if (amount >= 0 && amount <= max && amount == Math.rint(amount)) {
                return (long) amount;
            }
        }
        throw new IllegalArgumentException("Invalid estimate amount");
    }

    static void putDishes(Intent result, List<Dish> dishes) {
        ArrayList<Bundle> bundles = new ArrayList<>(dishes.size());
        for (Dish dish : dishes) {
            Bundle item = new Bundle();
            item.putString("name", dish.name);
            item.putString("portion", dish.portion);
            item.putInt("calories", dish.calories);
            putNutrient(item, "carbMg", dish.carbMg);
            putNutrient(item, "proteinMg", dish.proteinMg);
            putNutrient(item, "fatMg", dish.fatMg);
            bundles.add(item);
        }
        result.putParcelableArrayListExtra(RESULT, bundles);
    }

    private static void putNutrient(Bundle bundle, String name, Long value) {
        if (value != null) {
            bundle.putLong(name, value);
        }
    }

    static List<Dish> readDishes(Intent result) {
        ArrayList<Bundle> items = IntentCompat.getParcelableArrayListExtra(result, RESULT, Bundle.class);
        if (items == null) {
            return Collections.emptyList();
        }
        List<Dish> dishes = new ArrayList<>(items.size());
        for (Bundle item : items) {
            Dish dish = new Dish();
            dish.name = item.getString("name", "");
            dish.portion = item.getString("portion", "");
            dish.calories = item.getInt("calories");
            dish.carbMg = item.containsKey("carbMg") ? item.getLong("carbMg") : null;
            dish.proteinMg = item.containsKey("proteinMg") ? item.getLong("proteinMg") : null;
            dish.fatMg = item.containsKey("fatMg") ? item.getLong("fatMg") : null;
            dishes.add(dish);
        }
        return dishes;
    }
}
