package com.thanhfaith.healthify;

final class CalorieEstimate {
    // DRI for Energy (2023), adults, from inactive to very active.
    // https://www.ncbi.nlm.nih.gov/books/NBK591034/
    private static final double[][] MALE = {
            {753.07, 6.50, 14.10}, {581.47, 8.30, 14.94},
            {1004.82, 6.52, 15.91}, {-517.88, 15.61, 19.11}
    };
    private static final double[][] FEMALE = {
            {584.90, 5.72, 11.71}, {575.77, 6.60, 12.14},
            {710.25, 6.54, 12.34}, {511.83, 9.07, 12.56}
    };

    enum Goal {
        LOSS(-250, -500), MAINTAIN(0, 0), GAIN(300, 500);

        private final int gentle;
        private final int moderate;

        Goal(int gentle, int moderate) {
            this.gentle = gentle;
            this.moderate = moderate;
        }

        int adjustment(int level) {
            return level == 0 ? gentle : moderate;
        }
    }

    private CalorieEstimate() {}

    static int maintenance(double kg, double cm, int age, boolean female, int activity) {
        double[] equation = (female ? FEMALE : MALE)[activity];
        double energy = equation[0] - (female ? 7.01 : 10.83) * age
                + equation[1] * cm + equation[2] * kg;
        return (int) (Math.round(energy / 10.0) * 10);
    }

    static boolean belowAdultBmiRange(double kg, double cm) {
        return kg * 10_000 / (cm * cm) < 18.5;
    }
}
