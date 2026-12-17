package org.folio.service.uc;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.folio.rest.jaxrs.model.UCStatus;

public interface UcStatusService {

  CompletableFuture<UCStatus> checkByCredentialsId(String credentialsId, Map<String, String> okapiHeaders);

  CompletableFuture<UCStatus> checkByUser(Map<String, String> okapiHeaders);
}
