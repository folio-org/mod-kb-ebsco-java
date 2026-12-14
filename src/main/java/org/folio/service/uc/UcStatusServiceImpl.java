package org.folio.service.uc;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.folio.db.RowSetUtils.toUUID;
import static org.folio.rest.util.RequestHeadersUtil.tenantId;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import lombok.extern.log4j.Log4j2;
import org.folio.client.uc.UcApigeeEbscoClient;
import org.folio.client.uc.configuration.UcConfiguration;
import org.folio.repository.uc.DbUcSettings;
import org.folio.repository.uc.UcSettingsRepository;
import org.folio.rest.jaxrs.model.UCStatus;
import org.folio.rest.jaxrs.model.UCStatusAttributes;
import org.folio.rest.jaxrs.model.UCStatusAttributes.Reason;
import org.folio.service.kbcredentials.KbCredentialsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Checks whether Usage Consolidation is set up for the KB credentials (it has settings and the API
 * credentials are configured) and, if so, whether it can authenticate and reach EBSCO, using the same
 * calls as the save-time validation: obtain a token, then verify it with the KB credentials customer ID.
 * Not being set up is reported as not connected, not as an error.
 */
@Log4j2
@Service
public class UcStatusServiceImpl implements UcStatusService {

  private final KbCredentialsService kbCredentialsService;
  private final UcSettingsRepository settingsRepository;
  private final UcAuthService authService;
  private final UcApigeeEbscoClient ebscoClient;

  public UcStatusServiceImpl(@Qualifier("nonSecuredCredentialsService") KbCredentialsService kbCredentialsService,
                             UcSettingsRepository settingsRepository, UcAuthService authService,
                             UcApigeeEbscoClient ebscoClient) {
    this.kbCredentialsService = kbCredentialsService;
    this.settingsRepository = settingsRepository;
    this.authService = authService;
    this.ebscoClient = ebscoClient;
  }

  @Override
  public CompletableFuture<UCStatus> checkByCredentialsId(String credentialsId, Map<String, String> okapiHeaders) {
    log.debug("checkByCredentialsId:: Checking Usage Consolidation status for credentialsId: {}", credentialsId);
    // fails with 404 only when the KB credentials do not exist
    return kbCredentialsService.findById(credentialsId, okapiHeaders)
      .thenCompose(kbCredentials -> checkKb(kbCredentials.getId(), okapiHeaders));
  }

  @Override
  public CompletableFuture<UCStatus> checkByUser(Map<String, String> okapiHeaders) {
    log.debug("checkByUser:: Checking Usage Consolidation status for the user's KB credentials");
    // fails with 404 only when the user is not assigned to any KB credentials
    return kbCredentialsService.findByUser(okapiHeaders)
      .thenCompose(kbCredentials -> checkKb(kbCredentials.getId(), okapiHeaders));
  }

  private CompletableFuture<UCStatus> checkKb(String credentialsId, Map<String, String> okapiHeaders) {
    return settingsRepository.findByCredentialsId(toUUID(credentialsId), tenantId(okapiHeaders))
      .thenCompose(ucSettings -> ucSettings.isPresent()
                                 ? checkIfUcCredentialsPresent(ucSettings.get(), okapiHeaders)
                                 : notEnabled(credentialsId, "no settings"));
  }

  private CompletableFuture<UCStatus> checkIfUcCredentialsPresent(DbUcSettings ucSettings,
                                                                  Map<String, String> okapiHeaders) {
    return authService.checkCredentialsPresence(okapiHeaders).toCompletableFuture()
      .thenCompose(presence -> Boolean.TRUE.equals(presence.getAttributes().getIsPresent())
                               ? check(ucSettings, okapiHeaders)
                               : notEnabled(ucSettings.getKbCredentialsId(), "no API credentials"));
  }

  private CompletableFuture<UCStatus> notEnabled(Object credentialsId, String cause) {
    log.info("notEnabled:: Usage Consolidation is not enabled for credentialsId: {}, {}", credentialsId, cause);
    return completedFuture(toStatus(Optional.of(Reason.NOT_ENABLED)));
  }

  private CompletableFuture<UCStatus> check(DbUcSettings ucSettings, Map<String, String> okapiHeaders) {
    return verify(ucSettings.getCustomerId(), okapiHeaders)
      .thenCompose(failure -> failure.filter(Reason.VERIFICATION_FAILED::equals).isPresent()
                              ? retryWithNewToken(ucSettings.getCustomerId(), okapiHeaders)
                              : completedFuture(failure))
      .thenApply(failure -> {
        log.info("check:: Usage Consolidation status for credentialsId: {} is {}", ucSettings.getKbCredentialsId(),
          failure.map(reason -> "not connected, " + reason.value()).orElse("connected"));
        return toStatus(failure);
      });
  }

  /**
   * The token is cached, so a rejected check may only mean the cached token went stale:
   * drop it and check once more with a new one before reporting the failure.
   */
  private CompletableFuture<Optional<Reason>> retryWithNewToken(String customerId,
                                                                 Map<String, String> okapiHeaders) {
    log.debug("retryWithNewToken:: Verification failed, retrying with a new token");
    authService.invalidateToken(okapiHeaders);
    return verify(customerId, okapiHeaders);
  }

  /**
   * Returns the step that failed, or empty when Usage Consolidation is connected.
   */
  private CompletableFuture<Optional<Reason>> verify(String customerId, Map<String, String> okapiHeaders) {
    return authService.authenticate(okapiHeaders)
      .thenApply(Optional::of)
      .exceptionally(throwable -> {
        log.warn("verify:: Failed to obtain Usage Consolidation token: {}", throwable.getMessage());
        return Optional.empty();
      })
      .thenCompose(token -> token.map(s -> verifyCustomer(customerId, s))
        .orElseGet(() -> completedFuture(Optional.of(Reason.AUTHENTICATION_FAILED))));
  }

  private CompletableFuture<Optional<Reason>> verifyCustomer(String customerId, String token) {
    var configuration = UcConfiguration.builder().customerId(customerId).accessToken(token).build();
    return ebscoClient.verifyCredentials(configuration)
      .thenApply(valid -> Boolean.TRUE.equals(valid)
                          ? Optional.<Reason>empty()
                          : Optional.of(Reason.VERIFICATION_FAILED));
  }

  private UCStatus toStatus(Optional<Reason> failure) {
    return new UCStatus()
      .withType(UCStatus.Type.UC_STATUS)
      .withAttributes(new UCStatusAttributes()
        .withConnected(failure.isEmpty())
        .withReason(failure.orElse(null)));
  }
}
