package org.folio.rest.impl;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.HttpStatus.SC_NOT_FOUND;
import static org.folio.HttpStatus.SC_UNAUTHORIZED;
import static org.folio.repository.kbcredentials.KbCredentialsTableConstants.KB_CREDENTIALS_TABLE_NAME;
import static org.folio.repository.uc.UcCredentialsTableConstants.UC_CREDENTIALS_TABLE_NAME;
import static org.folio.repository.uc.UcSettingsTableConstants.UC_SETTINGS_TABLE_NAME;
import static org.folio.util.AssertTestUtil.assertErrorContainsTitle;
import static org.folio.util.KbCredentialsTestUtil.API_URL;
import static org.folio.util.KbCredentialsTestUtil.CREDENTIALS_NAME;
import static org.folio.util.KbCredentialsTestUtil.saveKbCredentials;
import static org.folio.util.TestUtil.clearDataFromTable;
import static org.folio.util.UcCredentialsTestUtil.STUB_CLIENT_ID;
import static org.folio.util.UcCredentialsTestUtil.STUB_CLIENT_SECRET;
import static org.folio.util.UcCredentialsTestUtil.setUpUcCredentials;
import static org.folio.util.UcSettingsTestUtil.UC_STATUS_ENDPOINT;
import static org.folio.util.UcSettingsTestUtil.UC_STATUS_USER_ENDPOINT;
import static org.folio.util.UcSettingsTestUtil.saveUcSettings;
import static org.folio.util.UcSettingsTestUtil.stubSettings;

import com.github.tomakehurst.wiremock.http.Fault;
import io.vertx.core.json.Json;
import org.folio.client.uc.model.UcAuthToken;
import org.folio.rest.jaxrs.model.JsonapiError;
import org.folio.rest.jaxrs.model.UCStatus;
import org.folio.rest.jaxrs.model.UCStatusAttributes;
import org.folio.rest.jaxrs.model.UCStatusAttributes.Reason;
import org.folio.util.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EholdingsUsageConsolidationStatusIntegrationTest extends IntegrationTestBase {

  private static final String TOKEN_PATH = "/oauth-proxy/token";
  private static final String VERIFY_PATH = "/uc/usageanalysis/analysismetrictype";
  private static final String ACCESS_TOKEN = "access_token";

  private String credentialsId;

  @BeforeEach
  void setUp() {
    credentialsId = saveKbCredentials(API_URL, CREDENTIALS_NAME, STUB_API_KEY, STUB_CUSTOMER_ID, vertx);
  }

  @AfterEach
  void tearDown() {
    clearDataFromTable(vertx, UC_CREDENTIALS_TABLE_NAME);
    clearDataFromTable(vertx, UC_SETTINGS_TABLE_NAME);
    clearDataFromTable(vertx, KB_CREDENTIALS_TABLE_NAME);
  }

  @Test
  void shouldReturnConnectedWhenConfigurationIsValid() {
    givenUcConfigured();
    mockAuthToken();
    mockVerificationAccepting(ACCESS_TOKEN);

    var body = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).asString();

    assertThat(Json.decodeValue(body, UCStatus.class)).isEqualTo(connected());
    assertThat(body).doesNotContain(STUB_CUSTOMER_ID, ACCESS_TOKEN, STUB_CLIENT_ID, STUB_CLIENT_SECRET);
  }

  @Test
  void shouldReturnConnectedForUserCredentials() {
    givenUcConfigured();
    mockAuthToken();
    mockVerificationAccepting(ACCESS_TOKEN);

    var actual = getWithOk(UC_STATUS_USER_ENDPOINT).as(UCStatus.class);

    assertThat(actual).isEqualTo(connected());
  }

  @Test
  void shouldReturnAuthenticationFailedWhenClientCredentialsAreRejected() {
    givenUcConfigured();
    mockPost(equalTo(TOKEN_PATH), "{}", SC_UNAUTHORIZED);

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.AUTHENTICATION_FAILED));
  }

  @Test
  void shouldReturnVerificationFailedWhenCustomerIdIsRejected() {
    givenUcConfigured();
    mockAuthToken();
    wm.stubFor(get(urlPathEqualTo(VERIFY_PATH)).willReturn(aResponse().withStatus(SC_UNAUTHORIZED)));

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.VERIFICATION_FAILED));
    wm.verify(2, postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
  }

  @Test
  void shouldReturnVerificationFailedWhenEbscoIsUnreachable() {
    givenUcConfigured();
    mockAuthToken();
    wm.stubFor(get(urlPathEqualTo(VERIFY_PATH)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.VERIFICATION_FAILED));
  }

  @Test
  void shouldReturnConnectedWhenCachedTokenIsStale() {
    givenUcConfigured();
    wm.stubFor(post(urlPathEqualTo(TOKEN_PATH)).inScenario("token").whenScenarioStateIs(STARTED)
      .willReturn(okJson(token("stale_token"))).willSetStateTo("refreshed"));
    wm.stubFor(post(urlPathEqualTo(TOKEN_PATH)).inScenario("token").whenScenarioStateIs("refreshed")
      .willReturn(okJson(token("fresh_token"))));
    mockVerificationAccepting("fresh_token");

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(connected());
  }

  @Test
  void shouldReturnNotEnabledWhenUcSettingsNotExist() {
    setUpUcCredentials(vertx);

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.NOT_ENABLED));
    wm.verify(0, postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
  }

  @Test
  void shouldReturnNotEnabledWhenUcCredentialsNotExist() {
    saveUcSettings(stubSettings(credentialsId), vertx);

    var actual = getWithOk(String.format(UC_STATUS_ENDPOINT, credentialsId)).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.NOT_ENABLED));
    wm.verify(0, postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
  }

  @Test
  void shouldReturnNotEnabledForUserCredentialsWithoutUcSettings() {
    setUpUcCredentials(vertx);

    var actual = getWithOk(UC_STATUS_USER_ENDPOINT).as(UCStatus.class);

    assertThat(actual).isEqualTo(notConnected(Reason.NOT_ENABLED));
  }

  @Test
  void shouldReturn404WhenKbCredentialsNotExist() {
    var unknownId = "11111111-1111-1111-a111-111111111111";

    var error = getWithStatus(String.format(UC_STATUS_ENDPOINT, unknownId), SC_NOT_FOUND)
      .as(JsonapiError.class);

    assertErrorContainsTitle(error, "KbCredentials not found by id");
  }

  private void givenUcConfigured() {
    saveUcSettings(stubSettings(credentialsId), vertx);
    setUpUcCredentials(vertx);
  }

  private void mockVerificationAccepting(String accessToken) {
    wm.stubFor(get(urlPathEqualTo(VERIFY_PATH))
      .withHeader("custkey", equalTo(STUB_CUSTOMER_ID))
      .withHeader("Authorization", equalTo("Bearer " + accessToken))
      .willReturn(ok()));
  }

  private String token(String accessToken) {
    return Json.encode(new UcAuthToken(accessToken, "Bearer", 3600L, "openid"));
  }

  private UCStatus connected() {
    return new UCStatus().withType(UCStatus.Type.UC_STATUS)
      .withAttributes(new UCStatusAttributes().withConnected(true));
  }

  private UCStatus notConnected(Reason reason) {
    return new UCStatus().withType(UCStatus.Type.UC_STATUS)
      .withAttributes(new UCStatusAttributes().withConnected(false).withReason(reason));
  }
}
