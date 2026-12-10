package com.thanhfaith.healthify;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

enum MealCategory {
    BREAKFAST(R.string.meal_breakfast, R.drawable.ic_health_breakfast),
    LUNCH(R.string.meal_lunch, R.drawable.ic_health_lunch),
    DINNER(R.string.meal_dinner, R.drawable.ic_health_dinner),
    SNACK(R.string.meal_snack, R.drawable.ic_health_snack),
    UNCLASSIFIED(R.string.meal_unclassified, R.drawable.ic_health_meal);

    @StringRes final int label;
    @DrawableRes final int icon;

    MealCategory(@StringRes int label, @DrawableRes int icon) {
        this.label = label;
        this.icon = icon;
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
