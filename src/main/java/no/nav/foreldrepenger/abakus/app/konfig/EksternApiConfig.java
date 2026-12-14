package no.nav.foreldrepenger.abakus.app.konfig;

import java.util.Set;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;
import no.nav.foreldrepenger.abakus.app.rest.ekstern.EksternDelingAvYtelserRestTjeneste;
import no.nav.vedtak.server.rest.AuthenticationFilter;
import no.nav.vedtak.server.rest.FpRestJacksonFeature;

@ApplicationPath(EksternApiConfig.API_URI)
public class EksternApiConfig extends Application {

    public static final String API_URI = "/ekstern/api";

    @Override
    public Set<Class<?>> getClasses() {
        return Set.of(
            AuthenticationFilter.class,
            FpRestJacksonFeature.class,
            EksternDelingAvYtelserRestTjeneste.class
        );
    }

}
