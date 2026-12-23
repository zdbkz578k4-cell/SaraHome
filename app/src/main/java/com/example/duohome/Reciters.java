package com.example.duohome;

/**
 * 5.7.0-car: the reciters' pencil drawings behind the wave (the approved mockup «الرصاص الفضي»), and where each came
 * from. They are drawn from freely licensed photographs (tools/reciters, RECITERS_LICENSE.txt); the licences ask for
 * the photographers' names, which the settings show under «عن الرسومات».
 */
final class Reciters {

    private static final class Drawing {
        /** The folders of his radio and of his surahs, in their addresses. */
        final String radio, surahs;
        final int res;
        final String name;
        /** Who made the photograph, and its licence. */
        final String credit;

        Drawing(String radio, String surahs, int res, String name, String credit) {
            this.radio = "/" + radio;
            this.surahs = "/" + surahs + "/";
            this.res = res;
            this.name = name;
            this.credit = credit;
        }
    }

    private static final Drawing[] ALL = {
            new Drawing("maher", "maher", R.drawable.reciter_maher, "ماهر المعيقلي", "وليد أيوب · CC BY-SA 3.0"),
            new Drawing("mishary_alafasi", "afs", R.drawable.reciter_afasy, "مشاري راشد العفاسي", "quranic.ru · Copyrighted free use"),
            new Drawing("abdulrahman_alsudaes", "sds", R.drawable.reciter_sudais, "عبدالرحمن السديس", "Prime Minister's Office, India · GODL-India"),
            new Drawing("saud_alshuraim", "shur", R.drawable.reciter_shuraim, "سعود الشريم", "Vice President's Secretariat, India · GODL-India"),
            new Drawing("yasser_aldosari", "yasser", R.drawable.reciter_dosari, "ياسر الدوسري", "MAL MALDIVE · CC BY-SA 4.0"),
            new Drawing("nasser_alqatami", "qtm", R.drawable.reciter_qatami, "ناصر القطامي", "Ayman dhū alghiná · CC BY-SA 4.0"),
            new Drawing("saad_alghamdi", "s_gmd", R.drawable.reciter_ghamdi, "سعد الغامدي", "الشيخ هيثم الدخين · CC BY-SA 4.0"),
            new Drawing("abdulbasit_abdulsamad_mojawwad", "basit", R.drawable.reciter_basit, "عبدالباسط عبدالصمد", "Public domain (1955)"),
            new Drawing("mohammed_siddiq_alminshawi", "minsh", R.drawable.reciter_minshawi, "محمد صديق المنشاوي", "Public domain (Egypt)"),
            new Drawing("mahmoud_khalil_alhussary", "husr", R.drawable.reciter_husary, "محمود خليل الحصري", "Public domain"),
            new Drawing("-", "ajm", R.drawable.reciter_ajmi, "أحمد العجمي", "أحمد زين · CC BY-SA 3.0"),
    };

    private Reciters() {
    }

    /** The drawing of the reciter an address belongs to (his radio's, or his surahs'), or 0. */
    static int drawing(String url) {
        for (Drawing d : ALL) {
            if (url != null && (url.endsWith(d.radio) || url.endsWith(d.surahs))) return d.res;
        }
        return 0;
    }

    /** For each drawing: the reciter, then the photograph's maker and its licence. */
    static String credits() {
        StringBuilder b = new StringBuilder();
        for (Drawing d : ALL) {
            if (b.length() > 0) b.append("\n\n");
            b.append(L10n.t(d.name)).append("\n").append(d.credit);
        }
        return b.toString();
    }
}
