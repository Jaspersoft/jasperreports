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
package net.sf.jasperreports.renderers.util;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.testng.Assert;
import org.testng.annotations.Test;
import org.w3c.dom.Document;

import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRRuntimeException;

/**
 * Tests that the ids of an SVG document and every kind of reference to them get the prefix,
 * and that nothing else does: references to ids the document does not have, colors, and
 * the parts of a style sheet that only look like references.
 */
public class SvgIdProcessorTest
{
	private static final String PREFIX = "p-";

	private static String process(String svg)
	{
		return process(svg, null);
	}

	/**
	 * Parses the SVG once, runs the font processor, if any, then the id processor on it, and writes it, as the HTML exporter does.
	 */
	private static String process(String svg, SvgFontProcessor fontProcessor)
	{
		try
		{
			RendererUtil rendererUtil = RendererUtil.getInstance(DefaultJasperReportsContext.getInstance());
			Document document = rendererUtil.parseSvg(svg.getBytes(StandardCharsets.UTF_8));
			if (fontProcessor != null)
			{
				fontProcessor.process(document);
			}
			new SvgIdProcessor(PREFIX).process(document);
			return rendererUtil.getSvgMarkup(document);
		}
		catch (JRException e)
		{
			throw new JRRuntimeException(e);
		}
	}

	private static String svg(String content)
	{
		return
			"<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
			+ "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"10\" height=\"10\">"
			+ content
			+ "</svg>";
	}

	private static void assertContains(String output, String expected)
	{
		Assert.assertTrue(output.contains(expected), "expected " + expected + " in:\n" + output);
	}

	private static void assertNotContains(String output, String unexpected)
	{
		Assert.assertFalse(output.contains(unexpected), "unexpected " + unexpected + " in:\n" + output);
	}

	@Test
	public void idsAndAttributeReferences()
	{
		String output = process(svg(
			"<defs id=\"defs1\"><clipPath id=\"clipPath1\"><rect width=\"5\" height=\"5\"/></clipPath>"
			+ "<linearGradient id=\"g\"><stop offset=\"0\"/></linearGradient>"
			+ "<linearGradient id=\"g2\" xlink:href=\"#g\"/></defs>"
			+ "<rect clip-path=\"url(#clipPath1)\" fill=\"url('#g2') red\" width=\"5\" height=\"5\"/>"
			+ "<rect style=\"fill: url( &quot;#g&quot; ); stroke: #000\" width=\"5\" height=\"5\"/>"
			+ "<use href=\"#clipPath1\"/>"
			));

		assertContains(output, "id=\"p-defs1\"");
		assertContains(output, "id=\"p-clipPath1\"");
		assertContains(output, "id=\"p-g\"");
		assertContains(output, "id=\"p-g2\"");
		assertContains(output, "xlink:href=\"#p-g\"");
		assertContains(output, "clip-path=\"url(#p-clipPath1)\"");
		assertContains(output, "fill=\"url('#p-g2') red\"");
		assertContains(output, "fill: url( &quot;#p-g&quot; ); stroke: #000");
		assertContains(output, "href=\"#p-clipPath1\"");
	}

	@Test
	public void otherReferencesKept()
	{
		String output = process(svg(
			"<clipPath id=\"c\"><rect width=\"5\" height=\"5\"/></clipPath>"
			+ "<rect clip-path=\"url(#other)\" fill=\"#c\" width=\"5\" height=\"5\"/>"
			+ "<a xlink:href=\"#JR_PAGE_ANCHOR_0_1\"><rect width=\"5\" height=\"5\"/></a>"
			+ "<a href=\"https://example.com/#c\"><rect width=\"5\" height=\"5\"/></a>"
			));

		assertContains(output, "id=\"p-c\"");
		// not an id of the document
		assertContains(output, "clip-path=\"url(#other)\"");
		assertContains(output, "xlink:href=\"#JR_PAGE_ANCHOR_0_1\"");
		// a color in an attribute, and a link to another document, though they end with an id of the document
		assertContains(output, "fill=\"#c\"");
		assertContains(output, "href=\"https://example.com/#c\"");
	}

	@Test
	public void styleSheetReferences()
	{
		String output = process(svg(
			"<style><![CDATA["
			+ "/* #c { } */ #c, rect > #d:hover { fill: #c; stroke: url(#d) } "
			+ "@media screen { #d { fill: url('#c') } } "
			+ "text[title=\"#c;{\"] { fill: #d }"
			+ "]]></style>"
			+ "<rect id=\"c\" width=\"5\" height=\"5\"/><rect id=\"d\" width=\"5\" height=\"5\"/>"
			));

		// selectors and url() references get the prefix, colors in declarations do not
		assertContains(output, "#p-c, rect > #p-d:hover { fill: #c; stroke: url(#p-d) }");
		assertContains(output, "@media screen { #p-d { fill: url('#p-c') } }");
		// the braces and semicolon in the string do not end the selector
		assertContains(output, "text[title=\"#p-c;{\"] { fill: #d }");
		// the CDATA section is kept, so the style sheet needs no escaping
		assertContains(output, "<![CDATA[");
	}

	@Test
	public void onlyAttributesOfTheData()
	{
		// with the DOCTYPE Batik writes, whose DTD gives the defaults
		String output = process(
			"<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
			+ "<!DOCTYPE svg PUBLIC '-//W3C//DTD SVG 1.0//EN' 'http://www.w3.org/TR/2001/REC-SVG-20010904/DTD/svg10.dtd'>\n"
			+ "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"10\" height=\"10\">"
			+ "<rect id=\"r\" width=\"5\" height=\"5\"/><use xlink:href=\"#r\"/></svg>"
			);

		assertContains(output, "<use xlink:href=\"#p-r\"/>");
		assertNotContains(output, "zoomAndPan");
		assertNotContains(output, "preserveAspectRatio");
		assertNotContains(output, "DOCTYPE");
	}

	@Test
	public void fontsInTheSamePass()
	{
		SvgFontProcessor fontProcessor = 
			new SvgFontProcessor(DefaultJasperReportsContext.getInstance(), Locale.US)
			{
				@Override
				public String getFontFamily(String fontFamily, Locale locale)
				{
					return "Dialog".equals(fontFamily) ? "'Report Font'" : fontFamily;
				}
			};
		String output = 
			process(
				svg("<g id=\"g\" font-family=\"Dialog\"><text style=\"fill: url(#g); font-family:'Dialog';\">x</text></g>"),
				fontProcessor
				);

		assertContains(output, "id=\"p-g\"");
		assertContains(output, "font-family=\" 'Report Font'\"");
		assertContains(output, "fill: url(#p-g); font-family: 'Report Font';");
	}

	@Test
	public void noXmlDeclaration()
	{
		String output = process(svg("<rect width=\"5\" height=\"5\"/>"));

		assertNotContains(output, "<?xml");
		assertContains(output, "<svg");
	}
}
