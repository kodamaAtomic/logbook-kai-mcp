package logbookmcp;

import jakarta.json.JsonObject;
import logbook.api.API;
import logbook.api.APIListenerSpi;
import logbook.net.RequestMetaData;
import logbook.net.ResponseMetaData;

/**
 * 母港のデータを受け取った時刻を記録する。起動直後に返すデータが前回終了時のものか見分けるために使う。
 */
@API("/kcsapi/api_port/port")
public class PortListener implements APIListenerSpi {

    static volatile Long lastPortAt = null;

    @Override
    public void accept(JsonObject json, RequestMetaData req, ResponseMetaData res) {
        lastPortAt = System.currentTimeMillis();
    }
}
