package org.folio.service.uc;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.folio.repository.uc.DbUcSettings;
import org.folio.rest.jaxrs.model.UCSettings;
import org.folio.rest.jaxrs.model.UCSettingsPatchRequest;
import org.folio.rest.jaxrs.model.UCSettingsPostRequest;

public interface UcSettingsService {

  CompletableFuture<UCSettings> fetchByUser(boolean includeMetricType, Map<String, String> okapiHeaders);

  CompletableFuture<DbUcSettings> fetchByUser(Map<String, String> okapiHeaders);

  CompletableFuture<UCSettings> fetchByCredentialsId(String credentialsId, boolean includeMetricType,
                                                     Map<String, String> okapiHeaders);

  CompletableFuture<DbUcSettings> fetchByCredentialsId(String credentialsId,
                                                     Map<String, String> okapiHeaders);

  /**
   * Disables Usage Consolidation for the KB credentials: deletes their settings, if any.
   * The API credentials are shared by all KB credentials, so they are kept.
   */
  CompletableFuture<Void> delete(String credentialsId, Map<String, String> okapiHeaders);

  CompletableFuture<Void> update(String credentialsId, UCSettingsPatchRequest patchRequest,
                                 Map<String, String> okapiHeaders);

  CompletableFuture<UCSettings> save(String credentialsId, UCSettingsPostRequest postRequest,
                                     Map<String, String> okapiHeaders);
}
