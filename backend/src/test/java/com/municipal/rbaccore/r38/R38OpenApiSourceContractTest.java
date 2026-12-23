package com.municipal.rbaccore.r38;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.shared.TestProjectPaths;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** 核对两个公开规范来自同一份契约，忽略对象键顺序。 */
class R38OpenApiSourceContractTest {
  /** 两种格式解析后的字段、数组成员和标量值完全相同。 */
  @Test
  @DisplayName("TC-R38 OpenAPI YAML 与派生 JSON 语义一致")
  void R38_YamlAndJsonDescribeSameContract() throws Exception {
    Path api = TestProjectPaths.repository().resolve("api");
    ObjectMapper mapper = new ObjectMapper();
    LoaderOptions options = new LoaderOptions();
    options.setAllowDuplicateKeys(false);
    try (Reader source = Files.newBufferedReader(api.resolve("openapi.yaml"), StandardCharsets.UTF_8)) {
      Object yaml = new Yaml(new SafeConstructor(options)).load(source);
      JsonNode expected = mapper.valueToTree(yaml);
      JsonNode actual = mapper.readTree(api.resolve("openapi.json").toFile());
      assertEquals(expected, actual);
    }
  }
}
