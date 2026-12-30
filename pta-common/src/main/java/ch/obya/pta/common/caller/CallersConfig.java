package ch.obya.pta.common.caller;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/** Who may call this service ({@code META-INF/microprofile-config.properties} has what every service shares). */
@ConfigMapping(prefix = "pta.callers")
public interface CallersConfig {

    enum Mode {
        /** nobody is asked: development of one service, and the tests of what it does */
        OFF,
        /** everybody is answered, and the log says who should not be: the time to give everybody a key */
        TELL,
        /** the default */
        REFUSE
    }

    Mode mode();

    /** The platform's main key. */
    Optional<String> key();

    /** Who this service is when it calls another. */
    String self();

    /** Who may call it. */
    Optional<List<String>> allowed();

    /** What only some of them may do, by a name of its own. */
    Map<String, Only> only();

    interface Only {
        /** The start of the paths, "*" for any one part: /customers/*&#47;anamnesis. */
        String path();

        /** Every method unless said. */
        @WithDefault("GET,HEAD,POST,PUT,PATCH,DELETE")
        List<String> methods();

        List<String> callers();
    }
}
