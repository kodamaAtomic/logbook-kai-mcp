package logbookmcp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import logbook.bean.Mission;
import logbook.bean.MissionCollection;
import logbook.bean.MissionCondition;
import logbook.bean.Ship;
import logbook.bean.ShipCollection;
import logbook.internal.kancolle.Missions;

/**
 * 航海日誌の［遠征確認］と同じ条件定義と判定処理で、指定した艦娘の編成が遠征の条件を満たすか判定する。
 * 艦娘を指定しないときは判定せず、条件だけを返す。
 */
final class MissionCheck {

    private static final String FLAGSHIP_LEVEL_SPARKLE = "旗艦レベル＋キラキラ";

    private MissionCheck() {
    }

    static Map<String, Object> check(List<Integer> shipIds, Integer missionId) throws IOException {
        Map<Integer, Ship> shipMap = ShipCollection.get().getShipMap();
        List<Ship> fleet = new ArrayList<>();
        List<Integer> unknown = new ArrayList<>();
        if (shipIds != null) {
            for (Integer id : shipIds) {
                Ship ship = shipMap.get(id);
                if (ship == null) {
                    unknown.add(id);
                } else {
                    fleet.add(ship);
                }
            }
        }
        List<Map<String, Object>> missions = new ArrayList<>();
        for (Mission mission : new ArrayList<>(MissionCollection.get().getMissionMap().values())) {
            if (missionId != null && !missionId.equals(mission.getId())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", mission.getId());
            Optional<MissionCondition> condition = Missions.getMissionCondition(mission.getId());
            if (condition.isPresent()) {
                MissionCondition cond = condition.get();
                if (cond.getGreatSuccessCondition() == null) {
                    cond.setGreatSuccessCondition(defaultGreatSuccessCondition());
                }
                if (shipIds != null) {
                    // 判定は条件に合った艦をリストから外していくので、毎回複製を渡す
                    cond.test(new ArrayList<>(fleet));
                    cond.getGreatSuccessCondition().test(new ArrayList<>(fleet));
                }
                m.put("success", cond.getResult());
                m.put("greatSuccess", cond.getGreatSuccessCondition().getResult());
                m.put("condition", node(cond));
                m.put("greatSuccessCondition", node(cond.getGreatSuccessCondition()));
            }
            missions.add(m);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unknownShips", unknown);
        result.put("missions", missions);
        return result;
    }

    /** 航海日誌の MissionCheck と同じ既定の大成功条件（キラキラ6隻） */
    private static MissionCondition defaultGreatSuccessCondition() {
        MissionCondition c = new MissionCondition();
        c.setType("艦隊");
        c.setCountType("キラキラ");
        c.setValue(6);
        return c;
    }

    private static Map<String, Object> node(MissionCondition c) {
        Map<String, Object> n = new LinkedHashMap<>();
        // 「旗艦レベル＋キラキラ」は判定するまで必要数が決まらず、toString() が失敗する
        boolean undecided = FLAGSHIP_LEVEL_SPARKLE.equals(c.getCountType()) && c.getValue() == null;
        n.put("text", undecided ? "旗艦レベルに応じたキラキラの数（旗艦Lv33未満は6隻、33以上は5隻、128以上は4隻）" : c.toString());
        n.put("result", c.getResult());
        if (c.getConditions() != null) {
            List<Map<String, Object>> children = new ArrayList<>();
            for (MissionCondition child : c.getConditions()) {
                children.add(node(child));
            }
            n.put("conditions", children);
        }
        return n;
    }
}
