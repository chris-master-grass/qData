-- Only run by the MySQL entrypoint on an empty local development volume.
USE qdata;
SOURCE /opt/qdata/asset-security/mysql/phase2.sql;
SOURCE /opt/qdata/asset-security/mysql/phase2-sample.sql;
SOURCE /opt/qdata/asset-security/mysql/phase3.sql;
SOURCE /opt/qdata/dashboard/mysql/20261223_D1_002_job_view.sql;
SOURCE /opt/qdata/data-service/mysql/20261223_D4_001_water_level_apis.sql;
SOURCE /opt/qdata/data-service/mysql/20261223_D4_002_demo_limits.sql;
SOURCE /opt/qdata/asset-security/mysql/20261224_P1_D6_02.sql;
SOURCE /opt/qdata/metadata/mysql/20261224_P1_D2_02.sql;
SOURCE /opt/qdata/metadata/mysql/20261224_P1_D2_03.sql;
SOURCE /opt/qdata/data-quality/mysql/20261224_P1_D3_01.sql;
SOURCE /opt/qdata/data-quality/mysql/20261224_P1_D3_02.sql;
SOURCE /opt/qdata/data-quality/mysql/20261224_P1_D3_03.sql;
SOURCE /opt/qdata/ai/mysql/20261224_P1_D5_03.sql;
SOURCE /opt/qdata/asset-security/mysql/20261224_P1_D6_03.sql;
SOURCE /opt/qdata/data-service/mysql/20261224_P1_D4_02.sql;
SOURCE /opt/qdata/asset-security/mysql/20261224_P1_D6_02_enable.sql;
