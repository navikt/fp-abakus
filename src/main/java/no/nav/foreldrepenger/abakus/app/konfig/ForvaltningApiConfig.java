package no.nav.foreldrepenger.abakus.app.konfig;

import java.util.HashSet;
import java.util.Set;

import io.swagger.v3.rest.integration.resources.OpenApiResource;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;
import no.nav.foreldrepenger.abakus.app.vedlikehold.ForvaltningRestTjeneste;
import no.nav.foreldrepenger.konfig.Environment;
import no.nav.vedtak.felles.prosesstask.rest.ProsessTaskRestTjeneste;
import no.nav.vedtak.openapi.OpenApiUtils;
import no.nav.vedtak.server.rest.AuthenticationFilter;
import no.nav.vedtak.server.rest.ForvaltningAuthorizationFilter;
import no.nav.vedtak.server.rest.FpRestJacksonFeature;

@ApplicationPath(ForvaltningApiConfig.API_URI)
public class ForvaltningApiConfig extends Application {

    public static final String API_URI = "/forvaltning/api";
    private static final Environment ENV = Environment.current();

    public ForvaltningApiConfig() {
        OpenApiUtils.setupOpenApi("Foreldrepenger Inntekt Arbeid Ytelse",
            ENV.getProperty("context.path", "/fpabakus"), getApplicationClasses(), this);
    }

    @Override
    public Set<Class<?>> getClasses() {
        var classes = new HashSet<>(getApplicationClasses());
        classes.add(AuthenticationFilter.class);
        classes.add(FpRestJacksonFeature.class);
        classes.add(ForvaltningAuthorizationFilter.class);
        classes.add(OpenApiResource.class);
        return Set.copyOf(classes);
    }

    private Set<Class<?>> getApplicationClasses() {
        return Set.of(ProsessTaskRestTjeneste.class, ForvaltningRestTjeneste.class);
    }

}
