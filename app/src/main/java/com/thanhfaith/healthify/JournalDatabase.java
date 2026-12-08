package com.thanhfaith.healthify;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.Insert;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.Upsert;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {JournalDatabase.Meal.class, JournalDatabase.Goal.class},
        version = 2, exportSchema = false)
public abstract class JournalDatabase extends RoomDatabase {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE meals ADD COLUMN category TEXT NOT NULL DEFAULT 'UNCLASSIFIED'");
        }
    };
    private static JournalDatabase instance;

    static synchronized JournalDatabase open(Context context) {
        if (instance == null) {
            instance = Room.databaseBuilder(context.getApplicationContext(),
                            JournalDatabase.class, "healthify.db")
                    .addMigrations(MIGRATION_1_2)
                    .build();
        }
        return instance;
    }

    abstract JournalDao journal();

    @Entity(tableName = "meals", indices = @Index({"uid", "day"}))
    public static class Meal {
        @PrimaryKey(autoGenerate = true) public long id;
        @NonNull public String uid = "";
        @NonNull public String day = "";
        @NonNull public String name = "";
        @NonNull public String portion = "";
        public int calories;
        @ColumnInfo(defaultValue = "'UNCLASSIFIED'")
        @NonNull public String category = MealCategory.UNCLASSIFIED.name();
    }

    @Entity(tableName = "goals")
    public static class Goal {
        @PrimaryKey @NonNull public String uid = "";
        public int calories;
    }

    @Dao
    public interface JournalDao {
        @Query("SELECT * FROM meals WHERE uid = :uid AND day = :day ORDER BY id DESC")
        List<Meal> meals(String uid, String day);

        @Query("SELECT COALESCE(SUM(calories), 0) FROM meals WHERE uid = :uid AND day = :day")
        long total(String uid, String day);

        @Query("SELECT * FROM goals WHERE uid = :uid")
        Goal goal(String uid);

        @Insert
        void insert(Meal meal);

        @Query("UPDATE meals SET day = :day, name = :name, portion = :portion, calories = :calories, "
                + "category = :category WHERE id = :id AND uid = :uid")
        void edit(String uid, long id, String day, String name, String portion, int calories,
                  String category);

        @Query("DELETE FROM meals WHERE id = :id AND uid = :uid")
        void delete(String uid, long id);

        @Upsert
        void saveGoal(Goal goal);
    }
}
