import eu.duckee.duckletwebserver.annotations.http_types.GetRequest;
import eu.duckee.duckletwebserver.annotations.http_types.PostRequest;
import eu.duckee.duckletwebserver.annotations.request.RequestHeader;
import eu.duckee.duckletwebserver.annotations.request.RequestMapping;
import eu.duckee.duckletwebserver.exchange.DuckletResponse;

import java.util.Optional;

@RequestMapping ("/test")
public class TestRoute {

    @GetRequest
    @RequestMapping("/miaw")
    public DuckletResponse oki(@RequestHeader("X-Document-Secret") String password) {
        return DuckletResponse.ok().sendJson("ok", password);
    }

    @PostRequest
    @RequestMapping("/miaw")
    public DuckletResponse postok() {
        return DuckletResponse.ok().sendJson("ok", "POSTED");
    }

}
