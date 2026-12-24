// SPDX-License-Identifier: Apache-2.0

package me.sandai.scheduling;

import me.sandai.power.ScenarioTable;
import me.sandai.power.ThermalRequest;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

/** Device-specific event encoding and CallSwitch. ScenarioTable owns wildcard matching. */
final class ScenarioRules {
    private static final int OTHER = 97;
    private static final int ON = 98;
    private static final int OFF = 99;

    // Exact listener names and column order in ODM setting.xml.
    enum Input {
        ForegroundGroup, TopActivity, Screen, Call, Camera, FloatWindow_2,
        SpecialForeground_2, PowerMode, IEC, LowTempCharge, SPTM_2, DemoPhoneMishow
    }

    enum Category { OTHER, GAME, MAPS, VIDEO }

    private final Map<String, Integer> foreground = new HashMap<>();
    private final Map<String, Integer> special = new HashMap<>();
    private final Set<String> cameraActivities = new HashSet<>();
    private Setting setting;

    ScenarioRules(InputStream bundled) throws IOException {
        Element root = read(bundled);
        readGroups(root, "foreground", foreground);
        readGroups(root, "special", special);
        Element activities = child(root, "camera-activities");
        cameraActivities.addAll(Arrays.asList(tokens(activities.getTextContent())));
        setting = new Setting(child(root, "setting"));
    }

    // Install a complete, validated table and processor together; keep the APK's package lists.
    void useOdm(InputStream odm) throws IOException {
        setting = new Setting(read(odm));
    }

    boolean isGame(String pkg, boolean androidGame) {
        if (pkg == null) return false;
        int group = foreground.getOrDefault(pkg, OTHER);
        return androidGame || group == 3 || group == 6 || group == 10;
    }

    private int foregroundGroup(String pkg, Category category, boolean game, int camera) {
        if (pkg == null) return OTHER;
        Integer known = foreground.get(pkg);
        if (known != null) return known;
        if (camera != OFF && "org.lineageos.aperture".equals(pkg)) return 7;
        // Keep the ApplicationInfo fallback for packages outside the stock list.
        switch (category) {
            case MAPS: return 11;
            case VIDEO: return 13;
            case GAME: return 3;
            default: return game ? 3 : OTHER;
        }
    }

    String group(String pkg, Category category, boolean game) {
        return switch (foregroundGroup(pkg, category, game, OFF)) {
            case 3, 6, 10 -> "game";
            case 1, 4, 7, 9, 11, 14 -> "other";
            default -> "general";
        };
    }

    private static int floatingGroup(String pkg) {
        if (pkg == null) return OFF;
        switch (pkg) {
            case "com.tencent.mm": return 1;
            case "com.alibaba.android.rimet": return 2;
            case "com.tencent.mobileqq": return 3;
            case "com.ss.android.lark": return 4;
            case "com.tencent.wework": return 5;
            default: return OFF;
        }
    }

    ThermalRequest resolve(String pkg, String activity, Category category, boolean game,
            boolean inCall, int camera, boolean performance, String floatingPkg, boolean interactive) {
        if (camera == 0) camera = OFF;
        // IEC, SPTM and demo mode have no live source: use their inactive listener defaults.
        // LowTempCharge has no source either; leave it unset rather than asserting a charge state.
        return request(state()
                .set(Input.ForegroundGroup, foregroundGroup(pkg, category, game, camera))
                .set(Input.TopActivity, cameraActivities.contains(activity) ? 1 : OTHER)
                .set(Input.Screen, interactive ? ON : OFF)
                .set(Input.Call, inCall ? ON : OFF)
                .set(Input.Camera, camera)
                .set(Input.FloatWindow_2, floatingGroup(floatingPkg))
                .set(Input.SpecialForeground_2, special.getOrDefault(pkg, OTHER))
                .set(Input.PowerMode, performance ? ON : OFF)
                .set(Input.IEC, OFF)
                .set(Input.SPTM_2, OFF)
                .set(Input.DemoPhoneMishow, OFF));
    }

    ScenarioTable<Input>.State state() {
        return setting.table.state();
    }

    ThermalRequest request(ScenarioTable<Input>.State state) {
        int scenario = state.match();
        // No dynamic game optimization or video-chat flag is supplied by this ROM.
        return new ThermalRequest(scenario, profile(scenario, null, null, false));
    }

    int profile(int scenario, Boolean optimize, Boolean needOptimize, boolean videoChat) {
        Map<String, Set<Integer>> groups = setting.groups;
        // CallSwitch runs before CSwitch's compound passthrough (702 and 1602 both select 19).
        if (groups.get("callGame").contains(scenario)) return 19;
        if (scenario >= 700 && (scenario < 900 || scenario >= 1600)) return scenario;
        int low = scenario % 100;
        if (!groups.get("need_map").contains(low)) return scenario;
        int prefix = scenario - low;
        if (groups.get("game").contains(low)) {
            Boolean override = optimize != null ? optimize : needOptimize;
            boolean enabled = override != null ? override : low >= 50;
            return prefix + (enabled ? 18 : 19);
        }
        if (groups.get("camera").contains(low)) return prefix + (videoChat ? 14 : 15);
        // The misspelling is the on-device group name.
        if (groups.get("unperfromance").contains(low)) return scenario - 50;
        return scenario;
    }

    private static Element read(InputStream in) throws IOException {
        try {
            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> {
                throw new SAXException("External entities are not thermal configuration");
            });
            return builder.parse(in).getDocumentElement();
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Cannot parse thermal configuration", e);
        }
    }

    private static String[] tokens(String text) {
        return text.trim().split("\\s+");
    }

    private static Element child(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        if (nodes.getLength() != 1) throw new IllegalArgumentException("Expected one " + tag);
        return (Element) nodes.item(0);
    }

    private static void readGroups(Element parent, String tag, Map<String, Integer> target) {
        NodeList nodes = parent.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element group = (Element) nodes.item(i);
            int id = Integer.parseInt(group.getAttribute("id"));
            for (String pkg : tokens(group.getTextContent())) target.put(pkg, id);
        }
    }

    private static final class Setting {
        final ScenarioTable<Input> table;
        final Map<String, Set<Integer>> groups = new HashMap<>();

        Setting(Element root) {
            if (!"setting".equals(root.getTagName())) {
                throw new IllegalArgumentException("Not a thermal setting");
            }
            NodeList listeners = child(root, "elements").getElementsByTagName("listener");
            Input[] columns = Input.values();
            if (listeners.getLength() != columns.length) {
                throw new IllegalArgumentException("Wrong thermal listener count");
            }
            for (int i = 0; i < columns.length; i++) {
                String name = ((Element) listeners.item(i)).getAttribute("name");
                if (!columns[i].name().equals(name)) {
                    throw new IllegalArgumentException("Unsupported thermal listener " + name);
                }
            }
            NodeList scenarios = child(root, "scenarios").getElementsByTagName("scenario");
            if (scenarios.getLength() == 0) throw new IllegalArgumentException("Empty thermal table");
            int[][] rows = new int[scenarios.getLength()][columns.length + 1];
            for (int i = 0; i < rows.length; i++) {
                Element row = (Element) scenarios.item(i);
                rows[i][0] = Integer.parseInt(row.getAttribute("id"));
                String[] values = tokens(row.getAttribute("defined"));
                if (values.length != columns.length) {
                    throw new IllegalArgumentException("Wrong thermal scenario width");
                }
                for (int j = 0; j < columns.length; j++) {
                    rows[i][j + 1] = Integer.parseInt(values[j]);
                }
            }
            table = new ScenarioTable<>(Input.class, rows);

            NodeList processors = child(root, "processors").getElementsByTagName("processor");
            for (int i = 0; i < processors.getLength(); i++) {
                Element processor = (Element) processors.item(i);
                // Game describes a separate optimization broadcast, not an sconfig transform.
                if (!"CallSwitch".equals(processor.getAttribute("name"))) continue;
                NodeList sets = processor.getElementsByTagName("group");
                for (int j = 0; j < sets.getLength(); j++) {
                    Element group = (Element) sets.item(j);
                    String name = group.getAttribute("name");
                    Set<Integer> ids = new HashSet<>();
                    for (String id : tokens(group.getAttribute("content"))) {
                        ids.add(Integer.parseInt(id));
                    }
                    if (name.isEmpty() || groups.put(name, ids) != null) {
                        throw new IllegalArgumentException("Invalid CallSwitch group " + name);
                    }
                }
            }
            if (!groups.keySet().containsAll(Set.of("need_map", "callGame", "game", "camera",
                    "unperfromance"))) {
                throw new IllegalArgumentException("Incomplete CallSwitch groups");
            }
            for (int id : groups.get("need_map")) {
                int low = id % 100;
                if (!groups.get("game").contains(low) && !groups.get("camera").contains(low)
                        && !groups.get("unperfromance").contains(low)) {
                    throw new IllegalArgumentException("Unmapped CallSwitch ID " + id);
                }
            }
            for (int id : groups.get("unperfromance")) {
                if (id % 100 < 50) throw new IllegalArgumentException("Invalid performance ID " + id);
            }
        }
    }
}
