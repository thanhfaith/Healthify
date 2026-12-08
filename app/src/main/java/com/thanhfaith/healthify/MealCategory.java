package com.thanhfaith.healthify;

import androidx.annotation.StringRes;

enum MealCategory {
    BREAKFAST(R.string.meal_breakfast),
    LUNCH(R.string.meal_lunch),
    DINNER(R.string.meal_dinner),
    SNACK(R.string.meal_snack),
    UNCLASSIFIED(R.string.meal_unclassified);

    @StringRes final int label;

    MealCategory(@StringRes int label) {
        this.label = label;
    }

    static MealCategory fromStoredValue(String value) {
        for (MealCategory category : values()) {
            if (category.name().equals(value)) {
                return category;
            }
        }
        return UNCLASSIFIED;
    }
}
