package io.github.debajdutta.orderservice.support;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Points every test context at the {@link TestPki} certificates: sets {@code CERTS_DIR}, which
 * the test application.properties uses for the SSL bundle ({@code file:${CERTS_DIR:../certs/dev}/...}). Without it, every
 * test would need the files from certs/generate-dev-certs.sh. Registered in META-INF/spring.factories (test only).
 */
public class TestCertificates implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addFirst(new MapPropertySource("test-certificates",
                Map.of("CERTS_DIR", TestPki.get().pemDirectory().toString())));
    }
}
