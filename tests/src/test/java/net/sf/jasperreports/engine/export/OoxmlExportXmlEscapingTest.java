/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2025 Cloud Software Group, Inc. All rights reserved.
 * https://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Jaspersoft,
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
 * along with JasperReports. If not, see <http://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.engine.export;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.testng.Assert;
import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import net.sf.jasperreports.engine.JRCommonText;
import net.sf.jasperreports.engine.JRPropertiesUtil.PropertySuffix;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.export.ooxml.JRDocxExporter;
import net.sf.jasperreports.engine.export.ooxml.JRPptxExporter;
import net.sf.jasperreports.engine.export.ooxml.JRXlsxExporter;
import net.sf.jasperreports.engine.export.ooxml.XlsxMetadataExporter;
import net.sf.jasperreports.engine.type.HyperlinkTypeEnum;
import net.sf.jasperreports.engine.util.JRStringUtil;
import net.sf.jasperreports.export.Exporter;
import net.sf.jasperreports.export.ExporterInput;
import net.sf.jasperreports.export.OutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleDocxExporterConfiguration;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimplePptxExporterConfiguration;
import net.sf.jasperreports.export.SimpleXlsxExporterConfiguration;
import net.sf.jasperreports.export.SimpleXlsxMetadataExporterConfiguration;
import net.sf.jasperreports.export.SimpleXlsxMetadataReportConfiguration;
import net.sf.jasperreports.export.SimpleXlsxReportConfiguration;
import net.sf.jasperreports.export.XlsReportConfiguration;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Checks that values coming from report data or report properties are XML encoded by the OOXML exporters,
 * so that they can neither inject XML nor produce documents that cannot be opened.
 * <p>
 * Each exported document is unzipped and all its XML parts are parsed. A value that is not encoded
 * makes the part fail to parse (the test values contain quotes, ampersands and angle brackets), and
 * the values read back from the parsed parts must match the original ones.
 * </p>
 */
public class OoxmlExportXmlEscapingTest
{
	private static final String COLUMN_TEXT = "Text";
	private static final String COLUMN_IMAGE = "Image";

	// item 1: the image hyperlink URL; if not encoded, the quote closes the Target attribute
	// and the duplicated Id attribute makes the relationships part invalid
	private static final String HYPERLINK_URL = "http://example.com/report?a=1&b=2\" Id=\"injected";

	// item 2: the image tooltip, written as the picture description in XLSX drawings
	private static final String IMAGE_TOOLTIP = "Tip \"1\" <b>bold</b> & more";

	// item 3: defined names
	private static final String VALID_DEFINED_NAME = "My.Name_1";
	private static final String VALID_DEFINED_NAME_VALUE = "IF(1<2,\"a&b\",\"c\")";
	private static final String INVALID_DEFINED_NAME = "bad\"name><definedName name=\"injected";
	// a non-English name (Hindi, with a combining vowel sign) must be kept
	private static final String NON_ENGLISH_DEFINED_NAME = "\u0928\u093e\u092e";

	// item 4: document metadata
	private static final String METADATA_TITLE = "R&D <Report> \"Q1\"";
	private static final String METADATA_SUBJECT = "Subject & <more>";
	private static final String METADATA_AUTHOR = "O'Brien & \"Co\"";
	private static final String METADATA_KEYWORDS = "a<b, c&d";
	private static final String METADATA_APPLICATION = "App <\"&\">";

	// item 5: a font name coming from styled text markup and from the element font
	private static final String FONT_NAME = "Evil\" injected=\"1 & <font>";

	@Test
	public void docx() throws Exception
	{
		JRDocxExporter exporter = new JRDocxExporter(createContext());
		SimpleDocxExporterConfiguration configuration = new SimpleDocxExporterConfiguration();
		configuration.setMetadataTitle(METADATA_TITLE);
		configuration.setMetadataSubject(METADATA_SUBJECT);
		configuration.setMetadataAuthor(METADATA_AUTHOR);
		configuration.setMetadataKeywords(METADATA_KEYWORDS);
		configuration.setMetadataApplication(METADATA_APPLICATION);
		exporter.setConfiguration(configuration);

		Map<String, Document> parts = export(exporter, createPrint());

		// item 1
		List<String> targets = attributeValues(parts, "word/_rels/document.xml.rels", "Relationship", "Target");
		Assert.assertTrue(targets.contains(HYPERLINK_URL), "image hyperlink target not preserved: " + targets);
		Assert.assertFalse(attributeValues(parts, "word/_rels/document.xml.rels", "Relationship", "Id").contains("injected"));

		assertMetadata(parts);

		// item 5
		List<String> fonts = attributeValues(parts, "word/document.xml", "rFonts", "ascii");
		Assert.assertTrue(fonts.contains(FONT_NAME), "font name not preserved: " + fonts);
		assertNoInjectedAttribute(parts);
	}

	@Test
	public void pptx() throws Exception
	{
		JRPptxExporter exporter = new JRPptxExporter(createContext());
		SimplePptxExporterConfiguration configuration = new SimplePptxExporterConfiguration();
		configuration.setMetadataTitle(METADATA_TITLE);
		configuration.setMetadataSubject(METADATA_SUBJECT);
		configuration.setMetadataAuthor(METADATA_AUTHOR);
		configuration.setMetadataKeywords(METADATA_KEYWORDS);
		configuration.setMetadataApplication(METADATA_APPLICATION);
		exporter.setConfiguration(configuration);

		Map<String, Document> parts = export(exporter, createPrint());

		assertMetadata(parts);

		// item 5
		List<String> fonts = attributeValues(parts, "ppt/slides/slide1.xml", "latin", "typeface");
		Assert.assertTrue(fonts.contains(FONT_NAME), "font name not preserved: " + fonts);
		assertNoInjectedAttribute(parts);
	}

	@Test
	public void xlsx() throws Exception
	{
		JRXlsxExporter exporter = new JRXlsxExporter(createContext());

		SimpleXlsxExporterConfiguration configuration = new SimpleXlsxExporterConfiguration();
		configuration.setMetadataTitle(METADATA_TITLE);
		configuration.setMetadataSubject(METADATA_SUBJECT);
		configuration.setMetadataAuthor(METADATA_AUTHOR);
		configuration.setMetadataKeywords(METADATA_KEYWORDS);
		configuration.setMetadataApplication(METADATA_APPLICATION);
		exporter.setConfiguration(configuration);

		SimpleXlsxReportConfiguration reportConfiguration = new SimpleXlsxReportConfiguration();
		reportConfiguration.setDefinedNames(definedNames());
		exporter.setConfiguration(reportConfiguration);

		assertXlsxParts(export(exporter, createPrint()));
	}

	@Test
	public void xlsxMetadata() throws Exception
	{
		XlsxMetadataExporter exporter = new XlsxMetadataExporter(createContext());

		SimpleXlsxMetadataExporterConfiguration configuration = new SimpleXlsxMetadataExporterConfiguration();
		configuration.setMetadataTitle(METADATA_TITLE);
		configuration.setMetadataSubject(METADATA_SUBJECT);
		configuration.setMetadataAuthor(METADATA_AUTHOR);
		configuration.setMetadataKeywords(METADATA_KEYWORDS);
		configuration.setMetadataApplication(METADATA_APPLICATION);
		exporter.setConfiguration(configuration);

		SimpleXlsxMetadataReportConfiguration reportConfiguration = new SimpleXlsxMetadataReportConfiguration();
		reportConfiguration.setColumnNames(new String[]{COLUMN_TEXT, COLUMN_IMAGE});
		reportConfiguration.setDefinedNames(definedNames());
		exporter.setConfiguration(reportConfiguration);

		assertXlsxParts(export(exporter, createPrint()));
	}

	@Test
	public void definedNameValidation()
	{
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("Name"));
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("_xlnm.Print_Titles"));
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("\\Name.1"));
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("Données_2025"));
		// Excel accepts the ? character anywhere but in the first position
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("IsValid?"), "the ? character is allowed after the first position");
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("Name?x"), "the ? character is allowed after the first position");
		// non-English names: a Hindi word with a combining vowel sign, an accent written as a separate
		// combining character, and names in other scripts
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("\u0928\u093e\u092e"), "Hindi name with a combining vowel sign");
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("Donne\u0301es"), "accent written as a combining character");
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("\u5408\u8a08_1"), "Chinese name");
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName("\u0418\u0442\u043e\u0433\u043e"), "Cyrillic name");

		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName(null));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName(""));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName("1Name"));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName(".Name"));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName("my name"));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName(INVALID_DEFINED_NAME));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName("a&b"));
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName("?Name"), "the ? character is not allowed first");
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName("\u093eName"), "a name cannot start with a combining mark");

		StringBuilder longName = new StringBuilder("N");
		while (longName.length() < 256)
		{
			longName.append('n');
		}
		Assert.assertFalse(ExcelAbstractExporter.isValidDefinedName(longName.toString()), "names longer than 255 characters are not allowed");
		Assert.assertTrue(ExcelAbstractExporter.isValidDefinedName(longName.substring(0, 255)));
	}

	private void assertXlsxParts(Map<String, Document> parts)
	{
		// item 2
		List<String> descriptions = attributeValues(parts, "xl/drawings/drawing1.xml", "cNvPr", "descr");
		Assert.assertTrue(descriptions.contains(IMAGE_TOOLTIP), "image description not preserved: " + descriptions);

		// item 3
		Document workbook = part(parts, "xl/workbook.xml");
		NodeList definedNames = workbook.getElementsByTagNameNS("*", "definedName");
		String validValue = null;
		boolean nonEnglishFound = false;
		for (int i = 0; i < definedNames.getLength(); i++)
		{
			Element definedName = (Element) definedNames.item(i);
			String name = definedName.getAttribute("name");
			Assert.assertNotEquals(name, INVALID_DEFINED_NAME, "the invalid defined name should have been skipped");
			Assert.assertNotEquals(name, "injected", "a defined name was injected");
			if (VALID_DEFINED_NAME.equals(name))
			{
				validValue = definedName.getTextContent();
			}
			else if (NON_ENGLISH_DEFINED_NAME.equals(name))
			{
				nonEnglishFound = true;
			}
		}
		Assert.assertEquals(validValue, VALID_DEFINED_NAME_VALUE, "defined name value not preserved");
		Assert.assertTrue(nonEnglishFound, "the non-English defined name should have been kept");

		assertMetadata(parts);

		// item 5: rich text run font in the shared strings and element font in the styles
		List<String> runFonts = attributeValues(parts, "xl/sharedStrings.xml", "rFont", "val");
		Assert.assertTrue(runFonts.contains(FONT_NAME), "run font name not preserved: " + runFonts);
		List<String> styleFonts = attributeValues(parts, "xl/styles.xml", "name", "val");
		Assert.assertTrue(styleFonts.contains(FONT_NAME), "style font name not preserved: " + styleFonts);
		assertNoInjectedAttribute(parts);
	}

	private void assertMetadata(Map<String, Document> parts)
	{
		Document core = part(parts, "docProps/core.xml");
		Assert.assertEquals(textOf(core, "title"), METADATA_TITLE);
		Assert.assertEquals(textOf(core, "subject"), METADATA_SUBJECT);
		Assert.assertEquals(textOf(core, "creator"), METADATA_AUTHOR);
		Assert.assertEquals(textOf(core, "keywords"), METADATA_KEYWORDS);

		Document app = part(parts, "docProps/app.xml");
		Assert.assertEquals(textOf(app, "Application"), METADATA_APPLICATION);
	}

	/**
	 * The test values try to inject an attribute named "injected"; it must not appear in any part.
	 */
	private void assertNoInjectedAttribute(Map<String, Document> parts)
	{
		for (Map.Entry<String, Document> part : parts.entrySet())
		{
			NodeList elements = part.getValue().getElementsByTagName("*");
			for (int i = 0; i < elements.getLength(); i++)
			{
				NamedNodeMap attributes = elements.item(i).getAttributes();
				for (int j = 0; j < attributes.getLength(); j++)
				{
					Node attribute = attributes.item(j);
					String name = attribute.getLocalName() == null ? attribute.getNodeName() : attribute.getLocalName();
					Assert.assertNotEquals(name, "injected", "attribute injected in " + part.getKey());
				}
			}
		}
	}

	private PropertySuffix[] definedNames()
	{
		String prefix = XlsReportConfiguration.PROPERTY_DEFINED_NAMES_PREFIX;
		return new PropertySuffix[]{
			new PropertySuffix(prefix + VALID_DEFINED_NAME, VALID_DEFINED_NAME, "=" + VALID_DEFINED_NAME_VALUE),
			new PropertySuffix(prefix + INVALID_DEFINED_NAME, INVALID_DEFINED_NAME, "Sheet1!$A$1"),
			new PropertySuffix(prefix + NON_ENGLISH_DEFINED_NAME, NON_ENGLISH_DEFINED_NAME, "1"),
		};
	}

	private SimpleJasperReportsContext createContext()
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		// the test font is not installed
		context.setProperty("net.sf.jasperreports.awt.ignore.missing.font", "true");
		return context;
	}

	private JasperPrint createPrint() throws IOException
	{
		JasperPrint jasperPrint = new JasperPrint();
		jasperPrint.setName("escaping");
		jasperPrint.setPageWidth(300);
		jasperPrint.setPageHeight(200);

		JRBasePrintPage page = new JRBasePrintPage();

		JRBasePrintText text = new JRBasePrintText(jasperPrint.getDefaultStyleProvider());
		text.setX(0);
		text.setY(0);
		text.setWidth(150);
		text.setHeight(20);
		text.setFontName(FONT_NAME);
		text.setMarkup(JRCommonText.MARKUP_STYLED_TEXT);
		text.setText("plain <style fontName=\"" + JRStringUtil.xmlEncode(FONT_NAME) + "\">styled</style>");
		text.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_COLUMN_NAME, COLUMN_TEXT);
		page.addElement(text);

		JRBasePrintImage image = new JRBasePrintImage(jasperPrint.getDefaultStyleProvider());
		image.setX(150);
		image.setY(0);
		image.setWidth(20);
		image.setHeight(20);
		image.setRenderer(SimpleDataRenderer.getInstance(png()));
		image.setHyperlinkType(HyperlinkTypeEnum.REFERENCE);
		image.setHyperlinkReference(HYPERLINK_URL);
		image.setHyperlinkTooltip(IMAGE_TOOLTIP);
		image.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_COLUMN_NAME, COLUMN_IMAGE);
		page.addElement(image);

		jasperPrint.addPage(page);
		return jasperPrint;
	}

	private byte[] png() throws IOException
	{
		BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

	/**
	 * Exports the report and parses all XML parts of the resulting package; a part that is not well formed fails the test.
	 */
	private Map<String, Document> export(Exporter<ExporterInput, ?, ?, OutputStreamExporterOutput> exporter, JasperPrint jasperPrint) throws Exception
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		exporter.setExporterInput(new SimpleExporterInput(jasperPrint));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		DocumentBuilder builder = documentBuilder();
		Map<String, Document> parts = new LinkedHashMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray())))
		{
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null)
			{
				String name = entry.getName();
				if (name.endsWith(".xml") || name.endsWith(".rels"))
				{
					byte[] content = readAll(zip);
					try
					{
						parts.put(name, builder.parse(new ByteArrayInputStream(content)));
					}
					catch (Exception e)
					{
						Assert.fail("part " + name + " is not well formed: " + e.getMessage(), e);
					}
				}
			}
		}
		Assert.assertFalse(parts.isEmpty(), "no XML parts exported");
		return parts;
	}

	private DocumentBuilder documentBuilder() throws Exception
	{
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setExpandEntityReferences(false);
		return factory.newDocumentBuilder();
	}

	private byte[] readAll(ZipInputStream zip) throws IOException
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int read;
		while ((read = zip.read(buffer)) >= 0)
		{
			bytes.write(buffer, 0, read);
		}
		return bytes.toByteArray();
	}

	private Document part(Map<String, Document> parts, String name)
	{
		Document document = parts.get(name);
		Assert.assertNotNull(document, "missing part " + name + "; parts: " + parts.keySet());
		return document;
	}

	private String textOf(Document document, String localName)
	{
		NodeList nodes = document.getElementsByTagNameNS("*", localName);
		Assert.assertEquals(nodes.getLength(), 1, "expected one " + localName + " element");
		return nodes.item(0).getTextContent();
	}

	/**
	 * Returns the values of an attribute, matched by local name regardless of its namespace,
	 * on all elements with the given local name in a part.
	 */
	private List<String> attributeValues(Map<String, Document> parts, String partName, String elementName, String attributeName)
	{
		List<String> values = new ArrayList<>();
		NodeList elements = part(parts, partName).getElementsByTagNameNS("*", elementName);
		for (int i = 0; i < elements.getLength(); i++)
		{
			NamedNodeMap attributes = elements.item(i).getAttributes();
			for (int j = 0; j < attributes.getLength(); j++)
			{
				Node attribute = attributes.item(j);
				String name = attribute.getLocalName() == null ? attribute.getNodeName() : attribute.getLocalName();
				if (attributeName.equals(name))
				{
					values.add(attribute.getNodeValue());
				}
			}
		}
		return values;
	}
}
