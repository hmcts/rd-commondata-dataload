package uk.gov.hmcts.reform.rd.commondata.smoketests;

import io.restassured.RestAssured;
import io.restassured.response.Response;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.OK;

public class SmokeTest {

    private final String targetInstance =
        StringUtils.defaultIfBlank(
            System.getenv("TEST_URL"),
            "http://localhost:8100"
        );

    @Test
    public void isRunningAndHealthy() {
        RestAssured.useRelaxedHTTPSValidation();

        Response response = RestAssured
            .given()
            .baseUri(targetInstance)
            .when()
            .get("/actuator/health")
            .then()
            .extract()
            .response();

        assertThat(response.statusCode())
            .as("GET %s/actuator/health status=%s body=%s",
                targetInstance, response.statusCode(), response.asString())
            .isEqualTo(OK.value());
        assertThat(response.asString()).contains("UP");
    }

    @Test
    public void loggersEndpointIsNotExposedAnonymously() {
        RestAssured.useRelaxedHTTPSValidation();

        Response response = RestAssured
            .given()
            .baseUri(targetInstance)
            .when()
            .get("/actuator/loggers")
            .then()
            .extract()
            .response();

        assertThat(response.statusCode())
            .as("GET %s/actuator/loggers status=%s body=%s",
                targetInstance, response.statusCode(), response.asString())
            .isEqualTo(NOT_FOUND.value());
    }
}
