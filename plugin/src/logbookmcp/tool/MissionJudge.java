package logbookmcp.tool;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/** 遠征の条件と判定結果を返す（本番は航海日誌の判定処理、テストはフィクスチャ）。 */
@FunctionalInterface
public interface MissionJudge {

    /** shipIds が null なら判定せず条件だけを返す。形は unknownShips と missions[]（condition, greatSuccessCondition の木）。 */
    JsonNode check(List<Integer> shipIds);
}
