package org.folio.repository.uc;

import static org.folio.repository.DbMetadataUtil.CREATED_BY_USER_ID_COLUMN;
import static org.folio.repository.DbMetadataUtil.CREATED_BY_USER_NAME_COLUMN;
import static org.folio.repository.DbMetadataUtil.CREATED_DATE_COLUMN;
import static org.folio.repository.DbMetadataUtil.UPDATED_BY_USER_ID_COLUMN;
import static org.folio.repository.DbMetadataUtil.UPDATED_BY_USER_NAME_COLUMN;
import static org.folio.repository.DbMetadataUtil.UPDATED_DATE_COLUMN;
import static org.folio.repository.DbUtil.getKbCredentialsTableName;
import static org.folio.repository.DbUtil.getUcSettingsTableName;
import static org.folio.repository.DbUtil.prepareQuery;
import static org.folio.repository.SqlQueryHelper.deleteQuery;
import static org.folio.repository.SqlQueryHelper.insertQuery;
import static org.folio.repository.SqlQueryHelper.leftJoinQuery;
import static org.folio.repository.SqlQueryHelper.selectQuery;
import static org.folio.repository.SqlQueryHelper.updateOnConflictedIdQuery;
import static org.folio.repository.SqlQueryHelper.whereQuery;
import static org.folio.repository.kbcredentials.KbCredentialsTableConstants.CUSTOMER_ID_COLUMN;

public final class UcSettingsTableConstants {

  public static final String UC_SETTINGS_TABLE_NAME = "usage_consolidation_settings";
  public static final String ID_COLUMN = "id";
  public static final String KB_CREDENTIALS_ID_COLUMN = "kb_credentials_id";
  public static final String CURRENCY_COLUMN = "currency";
  public static final String START_MONTH_COLUMN = "start_month";
  public static final String PLATFORM_TYPE_COLUMN = "platform_type";

  private static final String[] ALL_COLUMNS =
    {ID_COLUMN, KB_CREDENTIALS_ID_COLUMN, CURRENCY_COLUMN, START_MONTH_COLUMN,
     PLATFORM_TYPE_COLUMN, CREATED_DATE_COLUMN, CREATED_BY_USER_ID_COLUMN, CREATED_BY_USER_NAME_COLUMN,
     UPDATED_DATE_COLUMN, UPDATED_BY_USER_ID_COLUMN, UPDATED_BY_USER_NAME_COLUMN};

  private UcSettingsTableConstants() {
  }

  public static String selectUcSettingsByCredentialsId(String tenantId) {
    return prepareQuery(selectUcSettingsByCredentialsIdQuery(),
      getUcSettingsTableName(tenantId),
      getKbCredentialsTableName(tenantId));
  }

  public static String deleteUcSettingsByCredentialsId(String tenantId) {
    return prepareQuery(deleteUcSettingsByCredentialsIdQuery(), getUcSettingsTableName(tenantId));
  }

  public static String insertUcSettings(String tenantId) {
    return prepareQuery(insertUcSettings(), getUcSettingsTableName(tenantId));
  }

  public static String insertUcSettings() {
    return insertQuery(ALL_COLUMNS) + " " + updateOnConflictedIdQuery(ID_COLUMN, ALL_COLUMNS) + ";";
  }

  private static String deleteUcSettingsByCredentialsIdQuery() {
    return deleteQuery() + " " + whereQuery(KB_CREDENTIALS_ID_COLUMN) + ";";
  }

  private static String selectUcSettingsByCredentialsIdQuery() {
    String ucSettingsColumns = "t1.*";
    String customerIdColumn = "t2." + CUSTOMER_ID_COLUMN;
    return selectQuery(ucSettingsColumns, customerIdColumn) + " "
           + leftJoinQuery("%s", KB_CREDENTIALS_ID_COLUMN, ID_COLUMN) + " "
           + whereQuery("t1." + KB_CREDENTIALS_ID_COLUMN) + ";";
  }
}
