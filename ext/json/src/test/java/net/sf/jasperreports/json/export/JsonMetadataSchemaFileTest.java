/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * https://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Actian,
 * the following license terms apply:
 *
 * This program is part of JasperReports.
 *
 * JasperReports is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * JasperReports is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with JasperReports. If not, see <https://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.json.export;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.json.export.schema.*;
import net.sf.jasperreports.repo.RepositoryUtil;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Scanner;

/**
 * @author Narcis Marcu (narcism@users.sourceforge.net)
 */
public class JsonMetadataSchemaFileTest {

	private static final Log log = LogFactory.getLog(JsonMetadataSchemaFileTest.class);

    private RepositoryUtil repoUtil;
	private ObjectMapper objectMapper;
	private String expectedJsonOutput;
	private MetadataProcessor jsonProcessor;
	private boolean schemaIsValid;

    @BeforeClass
    public void setUp () {
		repoUtil = RepositoryUtil.getInstance(DefaultJasperReportsContext.getInstance());

		// Construct the same mapper that is used to read the JSON schema
		objectMapper = new ObjectMapper();
		objectMapper.configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true);
		objectMapper.configure(JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true);
		objectMapper.configure(JsonParser.Feature.ALLOW_COMMENTS, true);
    }

    @Test
    public void validateSchema_1() throws JRException {
		Scanner scanner =
				new Scanner(
						repoUtil.getInputStreamFromLocation("net/sf/jasperreports/export/json/TestSchema1.json"),
						StandardCharsets.UTF_8.name()
				);

		JsonSchema jsonSchema = new JsonSchema();

		boolean isValid;
		try {
			jsonSchema.initialize(scanner.useDelimiter("\\A").next());

			if (log.isDebugEnabled()) {
				for (Map.Entry<String, SchemaNode> entry : jsonSchema.getPathToSchemaNodeMap().entrySet()) {
					log.debug("pathToSchemaNode: key: " + String.format("%-25s", entry.getKey()) + "; value: " + entry.getValue());
				}
			}

			isValid = true;
		} catch (JRException e) {
			if (log.isErrorEnabled()) {
				log.error(e.getMessage(), e);
			}

			isValid = false;
		}

        assert isValid;
		assert jsonSchema.getPathToSchemaNodeMap().containsKey(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".city");
		assert jsonSchema.getPathToSchemaNodeMap().get(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".city").getType().equals(NodeTypeEnum.OBJECT);

		assert jsonSchema.getPathToSchemaNodeMap().containsKey(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".products");
		assert jsonSchema.getPathToSchemaNodeMap().get(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".products").getType().equals(NodeTypeEnum.ARRAY);
		assert jsonSchema.getPathToSchemaNodeMap().get(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".products").getMembers().size() == 4;

		assert jsonSchema.getPathToSchemaNodeMap().containsKey(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".customers");
		assert jsonSchema.getPathToSchemaNodeMap().get(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".customers").getType().equals(NodeTypeEnum.ARRAY);
		assert jsonSchema.getPathToSchemaNodeMap().get(JsonSchema.JSON_SCHEMA_ROOT_NAME + ".customers").getMembers().size() == 2;
	}

	@Test
	public void validateSchema_2() throws JRException {
		Scanner scanner =
				new Scanner(
						repoUtil.getInputStreamFromLocation("net/sf/jasperreports/export/json/TestSchema2.json"),
						StandardCharsets.UTF_8.name()
				);

		JsonSchema jsonSchema = new JsonSchema();

		boolean isValid = true;
		try {
			jsonSchema.initialize(scanner.useDelimiter("\\A").next());
		} catch (JRException e) {
			if (log.isErrorEnabled()) {
				log.error(e.getMessage());
			}

			isValid = false;
		}

		assert !isValid;
	}

	@BeforeMethod
	public void prepare(Method method) throws JRException {
		String methodName = method.getName();
		String methodPrefix = "validateJsonForSchema_";

		String expectedResultPathPrefix = "net/sf/jasperreports/export/json/expectedResultFor_Schema";
		String schemaPathPrefix = "net/sf/jasperreports/export/json/TestSchema";

		if (methodName.startsWith(methodPrefix)) {
			String suffix = methodName.substring(methodPrefix.length());

			String schemaPath = schemaPathPrefix + suffix + ".json";
			Scanner scanner = new Scanner(repoUtil.getInputStreamFromLocation(schemaPath), StandardCharsets.UTF_8.name());

			JsonSchema jsonSchema = new JsonSchema();
			schemaIsValid = true;
			try {
				jsonSchema.initialize(scanner.useDelimiter("\\A").next());

				if (log.isDebugEnabled()) {
					for (Map.Entry<String, SchemaNode> entry : jsonSchema.getPathToSchemaNodeMap().entrySet()) {
						log.debug("pathToSchemaNode: key: " + String.format("%-25s", entry.getKey()) + "; value: " + entry.getValue());
					}
				}

				StringWriter sw = new StringWriter();
				jsonProcessor = new JsonMetadataProcessor(jsonSchema, sw);
				jsonProcessor.getMetadataWriter().writeHeader();
			} catch (Exception e) {
				if (log.isErrorEnabled()) {
					log.error(e.getMessage(), e);
				}
				schemaIsValid = false;
			}

			String expectedResultPath = expectedResultPathPrefix + suffix + ".json";
			scanner = new Scanner(repoUtil.getInputStreamFromLocation(expectedResultPath), StandardCharsets.UTF_8.name());
			expectedJsonOutput = scanner.useDelimiter("\\A").next();
		}
	}

	private boolean isGeneratedJsonValid() {
		String generatedJson = jsonProcessor.getMetadataWriter().getWriter().toString();

		if (log.isDebugEnabled()) {
			log.debug("The generated JSON:\n" + generatedJson);

			log.debug("The Expected JSON:\n" + expectedJsonOutput);
		}

		try {
			return objectMapper.readTree(generatedJson).equals(objectMapper.readTree(expectedJsonOutput));
		} catch (Exception e) {
			if (log.isErrorEnabled()) {
				log.error(e.getMessage(), e);
			}
			return false;
		}
	}

	@Test
	public void validateJsonForSchema_3() throws JRException, IOException {
		assert schemaIsValid;

		jsonProcessor.processElement(() -> "1", "product.id", false);
		jsonProcessor.processElement(() -> "2", "product.id", false);
		jsonProcessor.closeOpenNodes();

		assert isGeneratedJsonValid();
	}

	@Test
	public void validateJsonForSchema_4() throws JRException, IOException {
		assert schemaIsValid;

		jsonProcessor.processElement(() -> "id_1", "products.details.id", false);
		jsonProcessor.processElement(() -> "name_1", "products.details.name", false);
		jsonProcessor.processElement(() -> "id_2", "products.details.id", false);
		jsonProcessor.closeOpenNodes();

		assert isGeneratedJsonValid();
	}

	@Test
	public void validateJsonForSchema_5() throws JRException, IOException {
		assert schemaIsValid;

		jsonProcessor.processElement(() -> "id_1", "products.details.id", false);
		jsonProcessor.processElement(() -> "name_1", "products.details.name", false);
		jsonProcessor.processElement(() -> "order_id_1", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_2", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_3", "products.orderId", false);
		jsonProcessor.processElement(() -> "id_2", "products.details.id", false);
		jsonProcessor.processElement(() -> "order_id_4", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_5", "products.orderId", false);
		jsonProcessor.closeOpenNodes();

		assert isGeneratedJsonValid();
	}

	@Test
	public void validateJsonForSchema_6() throws JRException, IOException {
		assert schemaIsValid;

		jsonProcessor.processElement(() -> "id_1", "products.details.id", false);
		jsonProcessor.processElement(() -> "name_1", "products.details.name", false);
		jsonProcessor.processElement(() -> "order_id_1", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_2", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_3", "products.orderId", false);
		jsonProcessor.processElement(() -> "id_2", "products.details.id", false);
		jsonProcessor.processElement(() -> "order_id_4", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_5", "products.orderId", false);
		jsonProcessor.closeOpenNodes();

		assert isGeneratedJsonValid();
	}

	@Test
	public void validateJsonForSchema_7() throws JRException, IOException {
		assert schemaIsValid;

		jsonProcessor.processElement(() -> "id_1", "products.details.id", false);
		jsonProcessor.processElement(() -> "name_1", "products.details.name", false);
		jsonProcessor.processElement(() -> "order_id_1", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_2", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_3", "products.orderId", false);
		jsonProcessor.processElement(() -> "id_2", "products.details.id", false);
		jsonProcessor.processElement(() -> "order_id_4", "products.orderId", false);
		jsonProcessor.processElement(() -> "order_id_5", "products.orderId", false);
		jsonProcessor.closeOpenNodes();

		assert isGeneratedJsonValid();
	}
}
