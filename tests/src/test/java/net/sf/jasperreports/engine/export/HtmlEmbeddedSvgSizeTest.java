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
package net.sf.jasperreports.engine.export;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;
import net.sf.jasperreports.export.SimpleHtmlReportConfiguration;
import net.sf.jasperreports.export.type.HtmlSizeUnitEnum;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Tests that unrotated embedded SVG images exported to HTML are sized like the cell around them,
 * that is in the exporter's size unit and with the zoom ratio and report DPI applied, for every scale image type.
 * <p>
 * Every length is converted to the CSS px a browser shows it at, then to report pixels, so the
 * expected values are the same for every zoom ratio, report DPI and size unit.
 * <p>
 * The SVG is twice as wide as it is high. Each scale image type gets a box of 120 x 80 and one
 * of 120 x 40, both with 4 padding, so that RETAIN_SHAPE is sized by its width in the first and by
 * its height in the second.
 */
public class HtmlEmbeddedSvgSizeTest
{
	private static final ScaleImageEnum[] SCALES = {ScaleImageEnum.FILL_FRAME, ScaleImageEnum.CLIP, ScaleImageEnum.RETAIN_SHAPE};
	private static final int[] BOX_HEIGHTS = {80, 40};

	private static final int BOX_WIDTH = 120;
	private static final int PADDING = 4;

	// in report pixels; well under the error of rounding to whole pixels, well over float noise
	private static final double TOLERANCE = 0.05;

	// CSS px per CSS pt
	private static final double PX_PER_PT = 96.0 / 72.0;

	private static final String SVG =
		"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
		+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"40\" height=\"20\">\n"
		+ "<rect x=\"0\" y=\"0\" width=\"40\" height=\"20\" fill=\"black\"/>\n"
		+ "</svg>\n";

	// the svg elements written by the exporter, not the embedded document's own, which declares its namespace
	private static final Pattern EXPORTER_SVG = Pattern.compile("<svg (?!xmlns)[^>]*>");

	@DataProvider
	public Object[][] cases()
	{
		return new Object[][] {
			// zoom ratio, size unit, report DPI
			{1f, HtmlSizeUnitEnum.PIXEL, 72},
			{2f, HtmlSizeUnitEnum.PIXEL, 72},
			{1f, HtmlSizeUnitEnum.POINT, 72},
			{1f, HtmlSizeUnitEnum.PIXEL, 144},
			{1.5f, HtmlSizeUnitEnum.POINT, 96},
		};
	}

	@Test(dataProvider = "cases")
	public void unrotatedSvgSize(float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws Exception
	{
		String html = export(zoomRatio, sizeUnit, reportDpi);

		// the CSS px a browser shows one report pixel at: the exporter writes a length of n report pixels
		// as n * zoomRatio * 72 / reportDpi, followed by the size unit
		double scale = zoomRatio * 72.0 / reportDpi * (sizeUnit == HtmlSizeUnitEnum.POINT ? PX_PER_PT : 1);

		List<String> svgs = new ArrayList<>();
		Matcher matcher = EXPORTER_SVG.matcher(html);
		while (matcher.find())
		{
			svgs.add(matcher.group());
		}
		Assert.assertEquals(svgs.size(), SCALES.length * BOX_HEIGHTS.length, "inline SVGs, one per image");

		List<String> errors = new ArrayList<>();
		for (int i = 0; i < svgs.size(); i++)
		{
			String svg = svgs.get(i);
			ScaleImageEnum scaleImage = SCALES[i / BOX_HEIGHTS.length];
			int boxHeight = BOX_HEIGHTS[i % BOX_HEIGHTS.length];
			String label = scaleImage.getName() + " in " + BOX_WIDTH + "x" + boxHeight;

			double availableWidth = BOX_WIDTH - 2 * PADDING;
			double availableHeight = boxHeight - 2 * PADDING;

			String width = attribute(svg, "width");
			String height = attribute(svg, "height");
			if (scaleImage == ScaleImageEnum.RETAIN_SHAPE)
			{
				// one side fills the box, and the browser derives the other from the viewBox
				boolean byWidth = 2.0 > availableWidth / availableHeight;
				String side = byWidth ? width : height;
				Assert.assertNotNull(side, label + " has no " + (byWidth ? "width" : "height"));
				Assert.assertNull(byWidth ? height : width, label + " has both width and height");
				check(errors, label + (byWidth ? " width" : " height"), length(side, scale), byWidth ? availableWidth : availableHeight);
			}
			else
			{
				Assert.assertNotNull(width, label + " has no width");
				Assert.assertNotNull(height, label + " has no height");
				check(errors, label + " width", length(width, scale), availableWidth);
				check(errors, label + " height", length(height, scale), availableHeight);
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values at zoom " + zoomRatio + ", " + sizeUnit.getName()
			+ ", report DPI " + reportDpi + ":\n" + String.join("\n", errors));
	}

	private String export(float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("HtmlEmbeddedSvgSize");
		print.setDpi(reportDpi);
		print.setPageWidth(SCALES.length * BOX_HEIGHTS.length * (BOX_WIDTH + 10));
		print.setPageHeight(100);

		SimpleDataRenderer renderer = SimpleDataRenderer.getInstance(SVG.getBytes(StandardCharsets.UTF_8));
		JRBasePrintPage page = new JRBasePrintPage();
		for (int i = 0; i < SCALES.length * BOX_HEIGHTS.length; i++)
		{
			JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
			image.setX(i * (BOX_WIDTH + 10));
			image.setY(0);
			image.setWidth(BOX_WIDTH);
			image.setHeight(BOX_HEIGHTS[i % BOX_HEIGHTS.length]);
			image.getLineBox().setPadding(PADDING);
			image.setScaleImage(SCALES[i / BOX_HEIGHTS.length]);
			image.setRenderer(renderer);
			page.addElement(image);
		}
		print.addPage(page);

		SimpleHtmlReportConfiguration configuration = new SimpleHtmlReportConfiguration();
		configuration.setEmbedImage(true);
		configuration.setZoomRatio(zoomRatio);
		configuration.setSizeUnit(sizeUnit);

		StringWriter out = new StringWriter();
		HtmlExporter exporter = new HtmlExporter();
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleHtmlExporterOutput(out));
		exporter.setConfiguration(configuration);
		exporter.exportReport();
		return out.toString();
	}

	/**
	 * An SVG length attribute, in report pixels: a bare number is in CSS px, as are px, and pt are converted.
	 *
	 * @param scale the CSS px a browser shows one report pixel at
	 */
	private static double length(String value, double scale)
	{
		double px;
		if (value.endsWith("px"))
		{
			px = Double.parseDouble(value.substring(0, value.length() - 2));
		}
		else if (value.endsWith("pt"))
		{
			px = Double.parseDouble(value.substring(0, value.length() - 2)) * PX_PER_PT;
		}
		else
		{
			px = Double.parseDouble(value);
		}
		return px / scale;
	}

	private static String attribute(String tag, String name)
	{
		Matcher matcher = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
		return matcher.find() ? matcher.group(1) : null;
	}

	private static void check(List<String> errors, String what, double actual, double expected)
	{
		if (Math.abs(actual - expected) > TOLERANCE)
		{
			errors.add(String.format("%s: %.2f, expected %.2f", what, actual, expected));
		}
	}
}
