package ru.stageshow.pack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON-модели предметов. Перёд устройства - южная грань (+Z): при yaw=0 Display-сущность тоже смотрит на юг.
 * Модели вешаются на leather_horse_armor через custom_model_data, а tintindex 0 красит линзы и лампы цветом предмета.
 */
final class Models {
    private static final class Box {
        final double[] f, t;
        final Map<String, String> faces = new LinkedHashMap<>();

        Box(double x1, double y1, double z1, double x2, double y2, double z2) {
            f = new double[]{x1, y1, z1};
            t = new double[]{x2, y2, z2};
        }

        Box all(String tex) {
            for (String d : new String[]{"north", "east", "south", "west", "up", "down"})
                faces.put(d, "{\"texture\":\"#" + tex + "\"}");
            return this;
        }

        Box face(String dir, String tex, String uv, boolean tint) {
            faces.put(dir, "{\"texture\":\"#" + tex + "\"" + (uv == null ? "" : ",\"uv\":" + uv) + (tint ? ",\"tintindex\":0" : "") + "}");
            return this;
        }

        String json() {
            StringBuilder sb = new StringBuilder("{\"from\":" + arr(f) + ",\"to\":" + arr(t) + ",\"faces\":{");
            boolean first = true;
            for (var e : faces.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(e.getKey()).append("\":").append(e.getValue());
            }
            return sb.append("}}").toString();
        }

        private static String arr(double[] a) { return "[" + a[0] + "," + a[1] + "," + a[2] + "]"; }
    }

    private static final String FULL = "[0,0,16,16]";

    private static String model(List<Box> boxes, String... tex) {
        StringBuilder sb = new StringBuilder("{\"textures\":{");
        for (int i = 0; i < tex.length; i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(tex[i]).append("\":\"stageshow:item/").append(tex[i]).append('"');
        }
        sb.append(",\"particle\":\"stageshow:item/").append(tex[0]).append("\"},\"elements\":[");
        for (int i = 0; i < boxes.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(boxes.get(i).json());
        }
        sb.append("],\"display\":{")
                .append("\"gui\":{\"rotation\":[28,205,0],\"scale\":[0.78,0.78,0.78]},")
                .append("\"ground\":{\"scale\":[0.5,0.5,0.5],\"translation\":[0,3,0]},")
                .append("\"fixed\":{\"rotation\":[0,180,0],\"scale\":[1,1,1]},")
                .append("\"thirdperson_righthand\":{\"scale\":[0.5,0.5,0.5],\"translation\":[0,3,1]},")
                .append("\"firstperson_righthand\":{\"rotation\":[0,180,0],\"scale\":[0.55,0.55,0.55]},")
                .append("\"head\":{\"scale\":[1,1,1],\"translation\":[0,14,0]}}}");
        return sb.toString();
    }

    static Map<String, String> items() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("projector", projector());
        m.put("spotlight", spotlight());
        m.put("lamp", lamp());
        m.put("speaker", speaker());
        m.put("wand", wand());
        m.put("glowpad", "{\"textures\":{\"glow\":\"stageshow:item/glow\",\"particle\":\"stageshow:item/glow\"},\"elements\":[{\"from\":[0,8,0],\"to\":[16,8,16],\"shade\":false,"
                + "\"faces\":{\"up\":{\"texture\":\"#glow\",\"tintindex\":0,\"uv\":[0,0,16,16]},\"down\":{\"texture\":\"#glow\",\"tintindex\":0,\"uv\":[0,0,16,16]}}}]}");
        return m;
    }

    private static String projector() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(2, 3, 3, 14, 9, 12).all("body"));
        b.add(new Box(3.5, 9, 4.5, 12.5, 9.4, 10.5).all("vent"));
        b.add(new Box(5.5, 4, 12, 10.5, 8, 14).all("accent").face("south", "lens", FULL, true));
        b.add(new Box(5, 3.5, 11.6, 11, 8.5, 12).all("accent").face("south", "accent", null, false));
        b.add(new Box(3, 0, 4, 5, 3, 6).all("body"));
        b.add(new Box(11, 0, 4, 13, 3, 6).all("body"));
        b.add(new Box(3, 0, 9, 5, 3, 11).all("body"));
        b.add(new Box(11, 0, 9, 13, 3, 11).all("body"));
        b.add(new Box(14, 4, 5, 14.1, 8, 10).face("east", "grille", FULL, false));
        b.add(new Box(1.9, 4, 5, 2, 8, 10).face("west", "grille", FULL, false));
        b.add(new Box(11, 6.8, 12, 12.4, 8.2, 12.1).face("south", "led", FULL, false));
        b.add(new Box(7, 5, 2, 9, 7, 3).all("body"));
        return model(b, "body", "accent", "vent", "grille", "lens", "led");
    }

    private static String spotlight() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(4, 5, 3, 12, 11, 11).all("body"));
        b.add(new Box(5, 4, 3, 11, 12, 11).all("body"));
        b.add(new Box(3.5, 4.5, 11, 12.5, 11.5, 13).all("accent"));
        b.add(new Box(4.5, 3.5, 11, 11.5, 12.5, 13).all("accent"));
        b.add(new Box(5, 5, 13, 11, 11, 13.1).all("accent").face("south", "lens", FULL, true));
        b.add(new Box(5, 5, 0, 11, 11, 3).all("body").face("north", "vent", FULL, false));
        b.add(new Box(7, 1.5, 6, 9, 4, 8).all("accent"));
        b.add(new Box(5, 0, 4, 11, 1.5, 10).all("body"));
        return model(b, "body", "accent", "vent", "lens");
    }

    private static String wand() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(5.5, 1, 7, 10.5, 13, 9).all("body"));
        b.add(new Box(6, 11, 6.9, 10, 12.5, 9.1).all("accent"));
        b.add(new Box(6.5, 8, 9, 9.5, 10, 9.1).face("south", "led", FULL, false));
        b.add(new Box(6.5, 4.5, 9, 9.5, 6.5, 9.1).face("south", "led", FULL, false));
        b.add(new Box(7.8, 13, 7.8, 8.2, 16, 8.2).all("accent"));
        return model(b, "body", "accent", "led");
    }

    private static String lamp() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(6, 0, 6, 10, 3, 10).all("accent"));
        b.add(new Box(6.5, 3, 6.5, 9.5, 4.5, 9.5).all("body"));
        for (double[] d : new double[][]{{5, 4.5, 5, 11, 13.5, 11}, {4, 6, 4, 12, 12, 12}, {4.5, 5.2, 4.5, 11.5, 12.8, 11.5}}) {
            Box x = new Box(d[0], d[1], d[2], d[3], d[4], d[5]);
            for (String dir : new String[]{"north", "east", "south", "west", "up", "down"}) x.face(dir, "bulb", FULL, true);
            b.add(x);
        }
        return model(b, "bulb", "accent", "body");
    }

    private static String speaker() {
        List<Box> b = new ArrayList<>();
        b.add(new Box(3, 0, 4, 13, 15, 12).all("cabinet").face("south", "grille", "[0,0,10,15]", false));
        b.add(new Box(4.5, 1.5, 12, 11.5, 8.5, 12.1).face("south", "cone", FULL, false));
        b.add(new Box(6, 10, 12, 10, 14, 12.1).face("south", "cone", FULL, false));
        b.add(new Box(2.5, 0, 3.5, 13.5, 1, 12.5).all("accent"));
        b.add(new Box(2.5, 14.6, 3.5, 13.5, 15.4, 12.5).all("accent"));
        b.add(new Box(6, 15.4, 6, 10, 16, 10).all("accent"));
        return model(b, "cabinet", "grille", "cone", "accent");
    }

    static String horseArmorOverride() {
        return "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/leather_horse_armor\","
                + "\"layer1\":\"minecraft:item/leather_horse_armor_overlay\"},\"overrides\":["
                + "{\"predicate\":{\"custom_model_data\":1001},\"model\":\"stageshow:item/projector\"},"
                + "{\"predicate\":{\"custom_model_data\":1002},\"model\":\"stageshow:item/spotlight\"},"
                + "{\"predicate\":{\"custom_model_data\":1003},\"model\":\"stageshow:item/lamp\"},"
                + "{\"predicate\":{\"custom_model_data\":1004},\"model\":\"stageshow:item/speaker\"},"
                + "{\"predicate\":{\"custom_model_data\":1005},\"model\":\"stageshow:item/glowpad\"},"
                + "{\"predicate\":{\"custom_model_data\":1006},\"model\":\"stageshow:item/wand\"}]}";
    }

    private Models() {}
}
