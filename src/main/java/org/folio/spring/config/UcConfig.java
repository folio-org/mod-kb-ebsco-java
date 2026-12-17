package org.folio.spring.config;

import java.util.Map;
import org.folio.rest.jaxrs.model.ResourceCostPerUseCollectionItem;
import org.folio.rest.jaxrs.model.UCSettingsDataAttributes;
import org.folio.service.locale.LocaleSettingsService;
import org.folio.service.locale.LocaleSettingsServiceImpl;
import org.folio.service.uc.sorting.UcSortingComparatorProvider;
import org.folio.service.uc.sorting.UcSortingComparatorProviders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class UcConfig {

  @Bean
  public Map<Integer, UCSettingsDataAttributes.MetricType> metricTypeMapper() {
    return Map.of(
      33, UCSettingsDataAttributes.MetricType.TOTAL,
      36, UCSettingsDataAttributes.MetricType.UNIQUE
    );
  }

  @Bean
  public UcSortingComparatorProvider<ResourceCostPerUseCollectionItem> resourceUcSortingComparatorProvider() {
    return UcSortingComparatorProviders.forResources();
  }

  @Bean
  public LocaleSettingsService localeSettingsService() {
    return new LocaleSettingsServiceImpl();
  }
}
