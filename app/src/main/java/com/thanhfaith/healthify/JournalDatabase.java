package com.thanhfaith.healthify;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Embedded;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.Insert;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.Transaction;
import androidx.room.Upsert;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {JournalDatabase.Meal.class, JournalDatabase.Goal.class,
        JournalDatabase.WaterPreference.class, JournalDatabase.WaterEntry.class,
        JournalDatabase.Workout.class, JournalDatabase.WeightEntry.class,
        JournalDatabase.WeightGoal.class, JournalDatabase.MealItem.class,
        JournalDatabase.MealTemplate.class, JournalDatabase.TemplateItem.class},
        version = 8, exportSchema = false)
public abstract class JournalDatabase extends RoomDatabase {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE meals ADD COLUMN category TEXT NOT NULL DEFAULT 'UNCLASSIFIED'");
        }
    };
    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE water_preferences "
                    + "(uid TEXT NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL)");
            database.execSQL("CREATE TABLE water_entries "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, "
                    + "day TEXT NOT NULL, milliliters INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX index_water_entries_uid_day ON water_entries (uid, day)");
        }
    };
    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE workouts "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, "
                    + "day TEXT NOT NULL, name TEXT NOT NULL, minutes INTEGER NOT NULL, "
                    + "meters INTEGER NOT NULL, calories INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX index_workouts_uid_day ON workouts (uid, day)");
        }
    };
    private static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE weight_entries "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, "
                    + "measuredAt INTEGER NOT NULL, grams INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX index_weight_entries_uid_measuredAt "
                    + "ON weight_entries (uid, measuredAt)");
            database.execSQL("CREATE TABLE weight_goals "
                    + "(uid TEXT NOT NULL PRIMARY KEY, grams INTEGER NOT NULL)");
        }
    };
    private static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE meals ADD COLUMN itemCount INTEGER NOT NULL DEFAULT 1");
            database.execSQL("CREATE TABLE meal_items "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, mealId INTEGER NOT NULL, "
                    + "name TEXT NOT NULL, portion TEXT NOT NULL, calories INTEGER NOT NULL, "
                    + "carbMg INTEGER, proteinMg INTEGER, fatMg INTEGER, "
                    + "FOREIGN KEY(mealId) REFERENCES meals(id) ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_meal_items_mealId ON meal_items (mealId)");
            database.execSQL("INSERT INTO meal_items (mealId, name, portion, calories) "
                    + "SELECT id, name, portion, calories FROM meals");

            database.execSQL("CREATE TABLE meal_templates "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uid TEXT NOT NULL, name TEXT NOT NULL)");
            database.execSQL("CREATE INDEX index_meal_templates_uid ON meal_templates (uid)");
            database.execSQL("CREATE TABLE template_items "
                    + "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, templateId INTEGER NOT NULL, "
                    + "name TEXT NOT NULL, portion TEXT NOT NULL, calories INTEGER NOT NULL, "
                    + "carbMg INTEGER, proteinMg INTEGER, fatMg INTEGER, "
                    + "FOREIGN KEY(templateId) REFERENCES meal_templates(id) ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_template_items_templateId ON template_items (templateId)");
        }
    };
    private static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE weight_entries ADD COLUMN heightMm INTEGER");
        }
    };
    private static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE goals ADD COLUMN includesActivity INTEGER NOT NULL DEFAULT 0");
        }
    };
    private static JournalDatabase instance;

    static synchronized JournalDatabase open(Context context) {
        if (instance == null) {
            instance = Room.databaseBuilder(context.getApplicationContext(),
                            JournalDatabase.class, "healthify.db")
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build();
        }
        return instance;
    }

    abstract JournalDao journal();
    abstract WaterDao water();
    abstract WorkoutDao workouts();
    abstract WeightDao weight();

    @Entity(tableName = "meals", indices = @Index({"uid", "day"}))
    public static class Meal {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        @NonNull public String day = "";
        @NonNull public String name = "";
        @NonNull public String portion = "";
        public int calories;
        @ColumnInfo(defaultValue = "1")
        public int itemCount = 1;
        @ColumnInfo(defaultValue = "'UNCLASSIFIED'")
        @NonNull public String category = MealCategory.UNCLASSIFIED.name();
    }

    public static class Dish {
        @NonNull public String name = "";
        @NonNull public String portion = "";
        public int calories;
        public Long carbMg;
        public Long proteinMg;
        public Long fatMg;
    }

    @Entity(tableName = "meal_items", indices = @Index("mealId"),
            foreignKeys = @ForeignKey(entity = Meal.class, parentColumns = "id",
                    childColumns = "mealId", onDelete = ForeignKey.CASCADE))
    public static class MealItem {
        @PrimaryKey(autoGenerate = true) public long id;
        public long mealId;
        @Embedded @NonNull public Dish dish = new Dish();
    }

    @Entity(tableName = "meal_templates", indices = @Index("uid"))
    public static class MealTemplate {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        @NonNull public String name = "";
    }

    @Entity(tableName = "template_items", indices = @Index("templateId"),
            foreignKeys = @ForeignKey(entity = MealTemplate.class, parentColumns = "id",
                    childColumns = "templateId", onDelete = ForeignKey.CASCADE))
    public static class TemplateItem {
        @PrimaryKey(autoGenerate = true) public long id;
        public long templateId;
        @Embedded @NonNull public Dish dish = new Dish();
    }

    @Entity(tableName = "goals")
    public static class Goal {
        @PrimaryKey @NonNull public String uid = "";
        public int calories;
        @ColumnInfo(name = "includesActivity", defaultValue = "0")
        public boolean calculated;

        long intakeForGoal(long food, long exercise) {
            return food - exercise;
        }
    }

    @Entity(tableName = "water_preferences")
    public static class WaterPreference {
        @PrimaryKey @NonNull public String uid = "";
        public boolean enabled;
    }

    @Entity(tableName = "water_entries", indices = @Index({"uid", "day"}))
    public static class WaterEntry {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        @NonNull public String day = "";
        public int milliliters;
    }

    @Entity(tableName = "workouts", indices = @Index({"uid", "day"}))
    public static class Workout {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        @NonNull public String day = "";
        @NonNull public String name = "";
        public int minutes;
        public int meters;
        public int calories;
    }

    @Entity(tableName = "weight_entries", indices = @Index({"uid", "measuredAt"}))
    public static class WeightEntry {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        public long measuredAt;
        public int grams;
        public Integer heightMm;
    }

    @Entity(tableName = "weight_goals")
    public static class WeightGoal {
        @PrimaryKey @NonNull public String uid = "";
        public int grams;
    }

    public static class DailyCalories {
        @NonNull public String day = "";
        public long intake;
        public long burned;
        public long mealCount;
    }

    @Dao
    public interface WeightDao {
        @Query("SELECT * FROM weight_entries WHERE uid = :uid "
                + "ORDER BY measuredAt DESC, id DESC LIMIT 1")
        WeightEntry latest(String uid);

        @Query("SELECT heightMm FROM weight_entries WHERE uid = :uid AND heightMm IS NOT NULL "
                + "ORDER BY measuredAt DESC, id DESC LIMIT 1")
        Integer latestHeight(String uid);

        @Query("SELECT * FROM weight_entries WHERE uid = :uid AND measuredAt >= :start "
                + "ORDER BY measuredAt DESC, id DESC")
        List<WeightEntry> entries(String uid, long start);

        @Query("SELECT grams FROM weight_goals WHERE uid = :uid")
        Integer goal(String uid);

        @Upsert
        void saveGoal(WeightGoal goal);

        @Insert
        void insert(WeightEntry entry);

        @Query("UPDATE weight_entries SET grams = :grams, heightMm = :heightMm, measuredAt = :measuredAt "
                + "WHERE uid = :uid AND id = :id")
        void edit(String uid, long id, int grams, Integer heightMm, long measuredAt);

        @Query("DELETE FROM weight_entries WHERE uid = :uid AND id = :id")
        void delete(String uid, long id);
    }

    @Dao
    public interface WorkoutDao {
        @Query("SELECT * FROM workouts WHERE uid = :uid AND day = :day ORDER BY id DESC")
        List<Workout> entries(String uid, String day);

        @Insert
        void insert(Workout workout);

        @Query("UPDATE workouts SET day = :day, name = :name, minutes = :minutes, "
                + "meters = :meters, calories = :calories WHERE uid = :uid AND id = :id")
        void edit(String uid, long id, String day, String name, int minutes, int meters, int calories);

        @Query("DELETE FROM workouts WHERE uid = :uid AND id = :id")
        void delete(String uid, long id);
    }

    @Dao
    public interface WaterDao {
        @Query("SELECT enabled FROM water_preferences WHERE uid = :uid")
        Boolean enabled(String uid);

        @Upsert
        void savePreference(WaterPreference preference);

        @Query("SELECT * FROM water_entries WHERE uid = :uid AND day = :day ORDER BY id DESC")
        List<WaterEntry> entries(String uid, String day);

        @Insert
        void insert(WaterEntry entry);

        @Query("UPDATE water_entries SET milliliters = :milliliters WHERE uid = :uid AND id = :id")
        void edit(String uid, long id, int milliliters);

        @Query("DELETE FROM water_entries WHERE uid = :uid AND id = :id")
        void delete(String uid, long id);
    }

    @Dao
    public interface JournalDao {
        @Query("SELECT day, SUM(intake) AS intake, SUM(burned) AS burned, "
                + "SUM(mealCount) AS mealCount FROM ("
                + "SELECT day, SUM(calories) AS intake, 0 AS burned, COUNT(*) AS mealCount "
                + "FROM meals WHERE uid = :uid AND day BETWEEN :first AND :last GROUP BY day "
                + "UNION ALL "
                + "SELECT day, 0 AS intake, SUM(calories) AS burned, 0 AS mealCount "
                + "FROM workouts WHERE uid = :uid AND day BETWEEN :first AND :last GROUP BY day"
                + ") GROUP BY day ORDER BY day")
        List<DailyCalories> weeklyCalories(String uid, String first, String last);

        @Query("SELECT * FROM meals WHERE uid = :uid AND day = :day ORDER BY id DESC")
        List<Meal> meals(String uid, String day);

        @Query("SELECT COALESCE(SUM(calories), 0) FROM meals WHERE uid = :uid AND day = :day")
        long total(String uid, String day);

        @Query("SELECT * FROM goals WHERE uid = :uid")
        Goal goal(String uid);

        @Insert
        long insert(Meal meal);

        @Query("UPDATE meals SET day = :day, name = :name, portion = :portion, calories = :calories, "
                + "category = :category, itemCount = :itemCount WHERE id = :id AND uid = :uid")
        int edit(String uid, long id, String day, String name, String portion, int calories,
                 String category, int itemCount);

        @Query("SELECT i.name, i.portion, i.calories, i.carbMg, i.proteinMg, i.fatMg "
                + "FROM meal_items i JOIN meals m ON m.id = i.mealId "
                + "WHERE m.uid = :uid AND m.id = :id ORDER BY i.id")
        List<Dish> dishes(String uid, long id);

        @Query("DELETE FROM meal_items WHERE mealId = :id")
        void clearDishes(long id);

        @Insert
        void insertDishes(List<MealItem> items);

        @Transaction
        default void saveMeal(Meal meal, List<Dish> dishes) {
            Dish first = dishes.get(0);
            meal.name = first.name;
            meal.portion = first.portion;
            meal.itemCount = dishes.size();
            int total = 0;
            for (Dish dish : dishes) {
                total = Math.addExact(total, dish.calories);
            }
            meal.calories = total;
            long id = meal.id;
            if (id == 0) {
                id = insert(meal);
            } else {
                if (edit(meal.uid, id, meal.day, meal.name, meal.portion, total,
                        meal.category, meal.itemCount) == 0) {
                    throw new IllegalStateException("Meal not found for this account");
                }
                clearDishes(id);
            }
            List<MealItem> items = new ArrayList<>(dishes.size());
            for (Dish dish : dishes) {
                MealItem item = new MealItem();
                item.mealId = id;
                item.dish = dish;
                items.add(item);
            }
            insertDishes(items);
        }

        @Query("SELECT * FROM meal_templates WHERE uid = :uid ORDER BY id DESC")
        List<MealTemplate> templates(String uid);

        @Query("SELECT i.* "
                + "FROM template_items i JOIN meal_templates t ON t.id = i.templateId "
                + "WHERE t.uid = :uid AND t.id = :id ORDER BY i.id")
        List<TemplateItem> templateItems(String uid, long id);

        @Query("DELETE FROM meal_templates WHERE uid = :uid AND id = :id")
        void deleteTemplate(String uid, long id);

        @Query("DELETE FROM template_items WHERE id = :itemId AND templateId = :templateId "
                + "AND templateId IN (SELECT id FROM meal_templates WHERE uid = :uid)")
        int deleteTemplateItem(String uid, long templateId, long itemId);

        @Query("DELETE FROM meal_templates WHERE uid = :uid AND id = :id "
                + "AND NOT EXISTS (SELECT 1 FROM template_items WHERE templateId = :id)")
        void deleteEmptyTemplate(String uid, long id);

        @Transaction
        default void removeTemplateItem(String uid, long templateId, long itemId) {
            if (deleteTemplateItem(uid, templateId, itemId) > 0) {
                deleteEmptyTemplate(uid, templateId);
            }
        }

        @Insert
        long insertTemplate(MealTemplate template);

        @Insert
        void insertTemplateDishes(List<TemplateItem> items);

        @Transaction
        default void saveTemplate(String uid, long fromMeal, String name) {
            List<Dish> source = dishes(uid, fromMeal);
            if (source.isEmpty()) {
                throw new IllegalStateException("Meal not found for this account");
            }
            MealTemplate template = new MealTemplate();
            template.uid = uid;
            template.name = name;
            long id = insertTemplate(template);
            List<TemplateItem> items = new ArrayList<>(source.size());
            for (Dish dish : source) {
                TemplateItem item = new TemplateItem();
                item.templateId = id;
                item.dish = dish;
                items.add(item);
            }
            insertTemplateDishes(items);
        }

        @Query("DELETE FROM meals WHERE id = :id AND uid = :uid")
        void delete(String uid, long id);

        @Upsert
        void saveGoal(Goal goal);
    }
}
