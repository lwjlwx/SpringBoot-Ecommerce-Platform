package com.yunji.commerce;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.sql.Connection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs the shared transaction scenarios against an explicitly selected disposable MySQL schema. */
@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=create-drop", "app.seed-demo=true"})
@ActiveProfiles("mysql")
@EnabledIfEnvironmentVariable(named = "YUNJI_MYSQL_TEST_ENABLED", matches = "true")
class MySqlCommerceIntegrationTest extends CommerceIntegrationTest {

  @DynamicPropertySource
  static void configureDedicatedMySqlDatabase(DynamicPropertyRegistry registry) {
    String url = requiredEnvironment("YUNJI_MYSQL_TEST_URL");
    dedicatedSchema(url);
    String username = requiredEnvironment("YUNJI_MYSQL_TEST_USERNAME");
    String password = requiredEnvironment("YUNJI_MYSQL_TEST_PASSWORD");
    registry.add("spring.datasource.url", () -> url);
    registry.add("spring.datasource.username", () -> username);
    registry.add("spring.datasource.password", () -> password);
    registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
  }

  static String dedicatedSchema(String url) {
    if (!url.startsWith("jdbc:mysql://")) {
      throw new IllegalArgumentException("MySQL tests require a jdbc:mysql:// URL");
    }
    URI uri = URI.create(url.substring("jdbc:".length()));
    String path = uri.getRawPath();
    if (uri.getHost() == null
        || uri.getUserInfo() != null
        || uri.getFragment() != null
        || path == null
        || !path.matches("/yunji_it_[A-Za-z0-9_]+")) {
      throw new IllegalArgumentException(
          "MySQL tests can only recreate a dedicated database named yunji_it_<suffix>; "
              + "provide one host and no encoded database name or URL credentials");
    }
    return path.substring(1);
  }

  private static String requiredEnvironment(String name) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Set " + name + " before enabling MySQL tests");
    }
    return value;
  }

  @Test
  void databaseIsRealMySqlAndUsesDedicatedSchemaWithReadCommitted() throws Exception {
    String expectedSchema = dedicatedSchema(requiredEnvironment("YUNJI_MYSQL_TEST_URL"));
    try (Connection connection = jdbc.getDataSource().getConnection()) {
      assertEquals("MySQL", connection.getMetaData().getDatabaseProductName());
      assertEquals(expectedSchema, connection.getCatalog());
      assertEquals(Connection.TRANSACTION_READ_COMMITTED, connection.getTransactionIsolation());
      assertTrue(connection.getMetaData().getDatabaseMajorVersion() >= 8);
    }
    assertEquals(expectedSchema, jdbc.queryForObject("select database()", String.class));
    assertEquals(
        "READ-COMMITTED", jdbc.queryForObject("select @@transaction_isolation", String.class));
  }
}
