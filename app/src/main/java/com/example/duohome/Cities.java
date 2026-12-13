package com.example.duohome;

/** 5.0.0-car: the Saudi cities the weather can follow when the car has no GPS fix (were in PrayerTimes). */
final class Cities {
    static final class City {
        final String id;
        final String name;
        final double lat;
        final double lng;

        City(String id, String name, double lat, double lng) {
            this.id = id;
            this.name = name;
            this.lat = lat;
            this.lng = lng;
        }
    }

    /** Saudi cities, all on Asia/Riyadh time. */
    static final City[] CITIES = {
            new City("riyadh", "الرياض", 24.7136, 46.6753),
            new City("makkah", "مكة المكرمة", 21.4225, 39.8262),
            new City("madinah", "المدينة المنورة", 24.4672, 39.6111),
            new City("jeddah", "جدة", 21.4858, 39.1925),
            new City("dammam", "الدمام", 26.4207, 50.0888),
            new City("khobar", "الخبر", 26.2172, 50.1971),
            new City("taif", "الطائف", 21.2703, 40.4158),
            new City("abha", "أبها", 18.2164, 42.5053),
            new City("khamis", "خميس مشيط", 18.3061, 42.7290),
            new City("tabuk", "تبوك", 28.3835, 36.5662),
            new City("buraydah", "بريدة", 26.3592, 43.9818),
            new City("hail", "حائل", 27.5114, 41.7208),
            new City("hofuf", "الأحساء", 25.3833, 49.5864),
            new City("jubail", "الجبيل", 27.0046, 49.6460),
            new City("yanbu", "ينبع", 24.0895, 38.0618),
            new City("jazan", "جازان", 16.8892, 42.5511),
            new City("najran", "نجران", 17.5656, 44.2289),
            new City("baha", "الباحة", 20.0129, 41.4677),
            new City("arar", "عرعر", 30.9753, 41.0381),
            new City("sakaka", "سكاكا", 29.9697, 40.2064),
    };

    private Cities() {
    }

    static City city(String id) {
        for (City city : CITIES) {
            if (city.id.equals(id)) {
                return city;
            }
        }
        return CITIES[0];
    }

}
