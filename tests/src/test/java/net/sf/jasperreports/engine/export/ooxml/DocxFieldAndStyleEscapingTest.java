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
package net.sf.jasperreports.engine.export.ooxml;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.testng.Assert;
import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.design.JRDesignStyle;
import net.sf.jasperreports.engine.type.HyperlinkTargetEnum;
import net.sf.jasperreports.engine.type.HyperlinkTypeEnum;
import net.sf.jasperreports.export.Exporter;
import net.sf.jasperreports.export.ExporterInput;
import net.sf.jasperreports.export.OutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

/**
 * Checks the escaping of hyperlink field arguments in DOCX (issue 9) and of style names in DOCX and PPTX (issue 10).
 * <p>
 * For issue 9 the HYPERLINK field instruction is read back from the exported document and parsed the way Word
 * parses field arguments, so the test fails if a quote in the URL or the tooltip can end its argument and add
 * a field switch. For issue 10 the exported parts are parsed as XML and the style names read back must match.
 * </p>
 */
public class DocxFieldAndStyleEscapingTest
{
	// tries to end the URL argument and add a tooltip switch of its own; contains a backslash as well
	private static final String HYPERLINK_URL = "http://example.com/a\\b?q=\"x\" \\o \"injected";

	// tries to end the tooltip argument and add another switch
	private static final String HYPERLINK_TOOLTIP = "Say \"hi\" \\ then \\o \"bye";

	private static final String PARENT_STYLE_NAME = "Base \"S\" & <1>";
	private static final String CHILD_STYLE_NAME = "Child 'S' & <2> \"x\"";

	@Test
	public void fieldArgumentEscaping()
	{
		Assert.assertNull(JRDocxExporter.escapeFieldArgument(null));
		Assert.assertEquals(JRDocxExporter.escapeFieldArgument("plain text"), "plain text");
		Assert.assertEquals(JRDocxExporter.escapeFieldArgument("a\"b"), "a\\\"b");
		Assert.assertEquals(JRDocxExporter.escapeFieldArgument("a\\b"), "a\\\\b");
		// the backslash is escaped first, so the one added before the quote is not doubled
		Assert.assertEquals(JRDocxExporter.escapeFieldArgument("\\\""), "\\\\\\\"");
	}

	@Test
	public void fieldUrlEscaping()
	{
		Assert.assertNull(JRDocxExporter.escapeFieldUrl(null));
		Assert.assertEquals(JRDocxExporter.escapeFieldUrl("http://example.com/?a=1&b=2"), "http://example.com/?a=1&b=2");
		Assert.assertEquals(JRDocxExporter.escapeFieldUrl("http://example.com/?q=\"x\""), "http://example.com/?q=%22x%22");
		Assert.assertEquals(JRDocxExporter.escapeFieldUrl("C:\\docs\\file.docx"), "C:\\\\docs\\\\file.docx");
	}

	@Test
	public void docxHyperlinkField() throws Exception
	{
		Map<String, Document> parts = export(new JRDocxExporter(createContext()), createPrint());

		List<String> instructions = new ArrayList<>();
		NodeList instrTexts = part(parts, "word/document.xml").getElementsByTagNameNS("*", "instrText");
		for (int i = 0; i < instrTexts.getLength(); i++)
		{
			String instruction = instrTexts.item(i).getTextContent();
			if (instruction.trim().startsWith("HYPERLINK"))
			{
				instructions.add(instruction);
			}
		}
		Assert.assertEquals(instructions.size(), 1, "expected one HYPERLINK field: " + instructions);

		List<String> tokens = parseFieldInstruction(instructions.get(0));
		// HYPERLINK "url" \t "target" \o "tooltip"
		Assert.assertEquals(tokens.size(), 6, "unexpected field instruction tokens: " + tokens);
		Assert.assertEquals(tokens.get(0), "HYPERLINK");
		Assert.assertEquals(tokens.get(1), HYPERLINK_URL.replace("\"", "%22"), "URL argument not preserved");
		Assert.assertEquals(tokens.get(2), "\\t");
		Assert.assertEquals(tokens.get(3), "_blank");
		Assert.assertEquals(tokens.get(4), "\\o");
		Assert.assertEquals(tokens.get(5), HYPERLINK_TOOLTIP, "tooltip argument not preserved");
	}

	@Test
	public void docxStyleNames() throws Exception
	{
		Map<String, Document> parts = export(new JRDocxExporter(createContext()), createPrint());

		Element child = null;
		boolean parentFound = false;
		NodeList styles = part(parts, "word/styles.xml").getElementsByTagNameNS("*", "style");
		for (int i = 0; i < styles.getLength(); i++)
		{
			Element style = (Element) styles.item(i);
			String styleId = wordAttribute(style, "styleId");
			if (CHILD_STYLE_NAME.equals(styleId))
			{
				child = style;
			}
			else if (PARENT_STYLE_NAME.equals(styleId))
			{
				parentFound = true;
			}
		}
		Assert.assertNotNull(child, "child style id not preserved");
		Assert.assertTrue(parentFound, "parent style id not preserved");
		Assert.assertEquals(wordAttribute(firstChild(child, "name"), "val"), CHILD_STYLE_NAME, "style name not preserved");
		Assert.assertEquals(wordAttribute(firstChild(child, "basedOn"), "val"), PARENT_STYLE_NAME, "base style reference not preserved");

		Assert.assertTrue(
			attributeValues(part(parts, "word/document.xml"), "pStyle", "val").contains(CHILD_STYLE_NAME),
			"paragraph style reference not preserved"
			);
	}

	@Test
	public void pptxStyleNames() throws Exception
	{
		// the PPTX exporter currently writes paragraph properties itself, without a style reference,
		// so the paragraph helper that writes the a:pStyle reference is checked directly
		JasperPrint jasperPrint = createPrint();
		JRBasePrintText text = (JRBasePrintText) jasperPrint.getPages().get(0).getElements().get(0);

		StringWriter writer = new StringWriter();
		PptxParagraphHelper paragraphHelper = new PptxParagraphHelper(createContext(), writer, 72);
		paragraphHelper.exportProps(text);
		paragraphHelper.flush();

		String xml = "<root xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" + writer + "</root>";
		Document document;
		try
		{
			document = documentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e)
		{
			throw new AssertionError("paragraph properties are not well formed: " + writer, e);
		}
		Assert.assertEquals(
			attributeValues(document, "pStyle", "val"), 
			java.util.Collections.singletonList(CHILD_STYLE_NAME),
			"paragraph style reference not preserved"
			);

		// the full export must still produce well formed parts
		export(new JRPptxExporter(createContext()), jasperPrint);
	}

	/**
	 * Splits a field instruction into tokens the way Word reads field arguments: tokens are separated by
	 * spaces, a quoted argument may contain spaces, and inside it a backslash makes the next character literal.
	 * Unquoted tokens (the field name and the switches) are returned as they are.
	 */
	private List<String> parseFieldInstruction(String instruction)
	{
		List<String> tokens = new ArrayList<>();
		int i = 0;
		int length = instruction.length();
		while (i < length)
		{
			char c = instruction.charAt(i);
			if (Character.isWhitespace(c))
			{
				i++;
			}
			else if (c == '"')
			{
				StringBuilder token = new StringBuilder();
				i++;
				boolean closed = false;
				while (i < length)
				{
					char d = instruction.charAt(i);
					if (d == '\\' && i + 1 < length)
					{
						token.append(instruction.charAt(i + 1));
						i += 2;
					}
					else if (d == '"')
					{
						i++;
						closed = true;
						break;
					}
					else
					{
						token.append(d);
						i++;
					}
				}
				Assert.assertTrue(closed, "unterminated quoted argument in: " + instruction);
				tokens.add(token.toString());
			}
			else
			{
				int start = i;
				while (i < length && !Character.isWhitespace(instruction.charAt(i)))
				{
					i++;
				}
				tokens.add(instruction.substring(start, i));
			}
		}
		return tokens;
	}

	private SimpleJasperReportsContext createContext()
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		context.setProperty("net.sf.jasperreports.awt.ignore.missing.font", "true");
		return context;
	}

	private JasperPrint createPrint() throws JRException
	{
		JasperPrint jasperPrint = new JasperPrint();
		jasperPrint.setName("fieldAndStyleEscaping");
		jasperPrint.setPageWidth(300);
		jasperPrint.setPageHeight(200);

		JRDesignStyle parentStyle = new JRDesignStyle();
		parentStyle.setName(PARENT_STYLE_NAME);
		jasperPrint.addStyle(parentStyle);

		JRDesignStyle childStyle = new JRDesignStyle();
		childStyle.setName(CHILD_STYLE_NAME);
		childStyle.setParentStyle(parentStyle);
		jasperPrint.addStyle(childStyle);

		JRBasePrintPage page = new JRBasePrintPage();

		JRBasePrintText text = new JRBasePrintText(jasperPrint.getDefaultStyleProvider());
		text.setX(0);
		text.setY(0);
		text.setWidth(200);
		text.setHeight(20);
		text.setStyle(childStyle);
		text.setText("link");
		text.setHyperlinkType(HyperlinkTypeEnum.REFERENCE);
		text.setHyperlinkReference(HYPERLINK_URL);
		text.setHyperlinkTooltip(HYPERLINK_TOOLTIP);
		text.setHyperlinkTarget(HyperlinkTargetEnum.BLANK);
		page.addElement(text);

		jasperPrint.addPage(page);
		return jasperPrint;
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

	private Element firstChild(Element parent, String localName)
	{
		NodeList children = parent.getElementsByTagNameNS("*", localName);
		Assert.assertTrue(children.getLength() > 0, "missing " + localName + " element");
		return (Element) children.item(0);
	}

	/**
	 * Returns the value of an attribute matched by local name, whatever its namespace prefix.
	 */
	private String wordAttribute(Element element, String localName)
	{
		for (int i = 0; i < element.getAttributes().getLength(); i++)
		{
			org.w3c.dom.Node attribute = element.getAttributes().item(i);
			String name = attribute.getLocalName() == null ? attribute.getNodeName() : attribute.getLocalName();
			if (localName.equals(name))
			{
				return attribute.getNodeValue();
			}
		}
		return null;
	}

	private List<String> attributeValues(Document document, String elementName, String attributeName)
	{
		List<String> values = new ArrayList<>();
		NodeList elements = document.getElementsByTagNameNS("*", elementName);
		for (int i = 0; i < elements.getLength(); i++)
		{
			String value = wordAttribute((Element) elements.item(i), attributeName);
			if (value != null)
			{
				values.add(value);
			}
		}
		return values;
	}
}
