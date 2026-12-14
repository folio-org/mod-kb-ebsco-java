package org.folio.service.uc;

import static java.util.concurrent.CompletableFuture.completedFuture;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.ws.rs.NotFoundException;
import lombok.extern.log4j.Log4j2;
import org.folio.client.uc.UcApigeeEbscoClient;
import org.folio.client.uc.configuration.UcConfiguration;
import org.folio.repository.uc.DbUcSettings;
import org.folio.rest.jaxrs.model.UCStatus;
import org.folio.rest.jaxrs.model.UCStatusAttributes;
import org.folio.rest.jaxrs.model.UCStatusAttributes.Reason;
import org.springframework.stereotype.Service;

/**
 * Checks whether Usage Consolidation can authenticate and reach EBSCO, using the same calls as the
 * save-time validation: obtain a token, then verify it with the KB credentials customer ID.
 */
@Log4j2
@Service
public class UcStatusServiceImpl implements UcStatusService {

  static final String UC_CREDENTIALS_NOT_CONFIGURED_MESSAGE =
    "Usage Consolidation API credentials are not configured";

  private final UcSettingsService settingsService;
  private final UcAuthService authService;
  private final UcApigeeEbscoClient ebscoClient;

  public UcStatusServiceImpl(UcSettingsService settingsService, UcAuthService authService,
                             UcApigeeEbscoClient ebscoClient) {
    this.settingsService = settingsService;
    this.authService = authService;
    this.ebscoClient = ebscoClient;
  }

  @Override
  public CompletableFuture<UCStatus> checkByCredentialsId(String credentialsId, Map<String, String> okapiHeaders) {
    log.debug("checkByCredentialsId:: Checking Usage Consolidation status for credentialsId: {}", credentialsId);
    return settingsService.fetchByCredentialsId(credentialsId, okapiHeaders)
      .thenCompose(ucSettings -> check(ucSettings, okapiHeaders));
  }

  @Override
  public CompletableFuture<UCStatus> checkByUser(Map<String, String> okapiHeaders) {
    log.debug("checkByUser:: Checking Usage Consolidation status for the user's KB credentials");
    return settingsService.fetchByUser(okapiHeaders)
      .thenCompose(ucSettings -> check(ucSettings, okapiHeaders));
  }

  private CompletableFuture<UCStatus> check(DbUcSettings ucSettings, Map<String, String> okapiHeaders) {
    return requireUcCredentials(okapiHeaders)
      .thenCompose(v -> verify(ucSettings.getCustomerId(), okapiHeaders))
      .thenCompose(failure -> failure.filter(Reason.VERIFICATION_FAILED::equals).isPresent()
                              ? retryWithNewToken(ucSettings.getCustomerId(), okapiHeaders)
                              : completedFuture(failure))
      .thenApply(failure -> {
        log.info("check:: Usage Consolidation status for credentialsId: {} is {}", ucSettings.getKbCredentialsId(),
          failure.map(reason -> "not connected, " + reason.value()).orElse("connected"));
        return toStatus(failure);
      });
  }

  private CompletableFuture<Void> requireUcCredentials(Map<String, String> okapiHeaders) {
    return authService.checkCredentialsPresence(okapiHeaders).toCompletableFuture()
      .thenAccept(presence -> {
        if (!Boolean.TRUE.equals(presence.getAttributes().getIsPresent())) {
          throw new NotFoundException(UC_CREDENTIALS_NOT_CONFIGURED_MESSAGE);
        }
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
