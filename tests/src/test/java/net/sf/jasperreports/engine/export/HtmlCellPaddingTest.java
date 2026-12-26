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
import net.sf.jasperreports.engine.JRLineBox;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintElement;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;
import net.sf.jasperreports.export.SimpleHtmlReportConfiguration;
import net.sf.jasperreports.export.type.HtmlBorderCollapseEnum;
import net.sf.jasperreports.export.type.HtmlSizeUnitEnum;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Tests that the CSS padding of bordered text and image cells is the report padding less the part of the border
 * that browsers draw inside the cell, so that the content box of the cell is the one of the report element.
 * <p>
 * Report paddings are measured from the element's edge, which the border is centered on. Browsers draw half of
 * the border inside the cell when borders collapse, and all of it otherwise. Borders thinner than one CSS px
 * at the report DPI are written one CSS px wide, so the expected values use that width.
 * <p>
 * Lengths are converted back to report pixels, so the expected values are the same for every zoom ratio,
 * report DPI and size unit.
 */
public class HtmlCellPaddingTest
{
	private static final int BOX_WIDTH = 60;
	private static final int BOX_HEIGHT = 40;
	private static final int GAP = 10;

	// float noise only: the paddings are exact sums of halves of report pixels
	private static final double TOLERANCE = 0.001;

	private static final String SVG =
		"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
		+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"20\" height=\"10\">\n"
		+ "<rect x=\"0\" y=\"0\" width=\"20\" height=\"10\" fill=\"black\"/>\n"
		+ "</svg>\n";

	private static final Pattern TD_STYLE = Pattern.compile("<td[^>]* style=\"([^\"]*)\"");
	private static final Pattern PADDING = Pattern.compile("padding(?:-(top|left|bottom|right))?: ([0-9.]+)(?:px|pt);");

	private static final String[] SIDES = {"top", "left", "bottom", "right"};

	/**
	 * A bordered element: its kind, the border widths and the paddings, in report pixels, top, left, bottom, right.
	 * A border given for an image with boxPen false is set on the image's own pen instead of its box, on all sides.
	 */
	private static class Case
	{
		final String label;
		final boolean image;
		final boolean boxPen;
		final float[] borders;
		final int[] paddings;

		Case(String label, boolean image, boolean boxPen, float[] borders, int[] paddings)
		{
			this.label = label;
			this.image = image;
			this.boxPen = boxPen;
			this.borders = borders;
			this.paddings = paddings;
		}
	}

	private static final Case[] CASES = {
		new Case("text, same border and padding on all sides", false, true, new float[] {2, 2, 2, 2}, new int[] {6, 6, 6, 6}),
		new Case("text, different borders and paddings", false, true, new float[] {1, 3, 0, 0.25f}, new int[] {4, 5, 6, 7}),
		new Case("text, padding narrower than the border", false, true, new float[] {4, 4, 4, 4}, new int[] {1, 1, 1, 1}),
		new Case("image, box border", true, true, new float[] {2, 2, 2, 2}, new int[] {6, 3, 6, 3}),
		new Case("image, image pen", true, false, new float[] {2, 2, 2, 2}, new int[] {6, 3, 6, 3}),
	};

	@DataProvider
	public Object[][] configurations()
	{
		return new Object[][] {
			// border collapse, zoom ratio, size unit, report DPI
			{HtmlBorderCollapseEnum.COLLAPSE, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{HtmlBorderCollapseEnum.COLLAPSE, 2f, HtmlSizeUnitEnum.POINT, 72},
			{HtmlBorderCollapseEnum.COLLAPSE, 1f, HtmlSizeUnitEnum.PIXEL, 144},
			{HtmlBorderCollapseEnum.INITIAL, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{HtmlBorderCollapseEnum.INITIAL, 1.5f, HtmlSizeUnitEnum.PIXEL, 144},
		};
	}

	@Test(dataProvider = "configurations")
	public void borderedCellPadding(HtmlBorderCollapseEnum borderCollapse, float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws Exception
	{
		String html = export(borderCollapse, zoomRatio, sizeUnit, reportDpi);

		// the exporter writes a length of n report pixels as n * zoomRatio * 72 / reportDpi, in either size unit
		double scale = zoomRatio * 72.0 / reportDpi;

		// the test elements are the only bordered cells, and they are on one row, in the order of CASES
		List<String> styles = new ArrayList<>();
		Matcher matcher = TD_STYLE.matcher(html);
		while (matcher.find())
		{
			if (matcher.group(1).contains("border"))
			{
				styles.add(matcher.group(1));
			}
		}
		Assert.assertEquals(styles.size(), CASES.length, "bordered cells");

		// the width browsers draw a border at, in report pixels
		double minBorderWidth = reportDpi / 72.0;
		double insideShare = borderCollapse == HtmlBorderCollapseEnum.COLLAPSE ? 0.5 : 1;

		List<String> errors = new ArrayList<>();
		for (int i = 0; i < CASES.length; i++)
		{
			Case c = CASES[i];
			double[] written = paddings(styles.get(i), scale);
			for (int side = 0; side < SIDES.length; side++)
			{
				double border = c.borders[side] == 0 ? 0 : Math.max(c.borders[side], minBorderWidth);
				double expected = Math.max(0, c.paddings[side] - insideShare * border);
				if (Math.abs(written[side] - expected) > TOLERANCE)
				{
					errors.add(c.label + ", " + SIDES[side] + ": padding " + written[side] + ", expected " + expected
						+ " (style: " + styles.get(i) + ")");
				}
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong paddings with border-collapse " + borderCollapse.getName()
			+ ", zoom " + zoomRatio + ", " + sizeUnit.getName() + ", report DPI " + reportDpi + ":\n" + String.join("\n", errors));
	}

	private String export(HtmlBorderCollapseEnum borderCollapse, float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("HtmlCellPadding");
		print.setDpi(reportDpi);
		print.setPageWidth(CASES.length * (BOX_WIDTH + GAP));
		print.setPageHeight(BOX_HEIGHT + GAP);

		SimpleDataRenderer renderer = SimpleDataRenderer.getInstance(SVG.getBytes(StandardCharsets.UTF_8));
		JRBasePrintPage page = new JRBasePrintPage();
		for (int i = 0; i < CASES.length; i++)
		{
			Case c = CASES[i];
			JRBasePrintElement element;
			JRLineBox box;
			if (c.image)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setRenderer(renderer);
				if (!c.boxPen)
				{
					image.getLinePen().setLineWidth(c.borders[0]);
				}
				element = image;
				box = image.getLineBox();
			}
			else
			{
				JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
				text.setText("T" + i);
				element = text;
				box = text.getLineBox();
			}
			element.setX(i * (BOX_WIDTH + GAP));
			element.setY(0);
			element.setWidth(BOX_WIDTH);
			element.setHeight(BOX_HEIGHT);

			if (c.boxPen)
			{
				box.getTopPen().setLineWidth(c.borders[0]);
				box.getLeftPen().setLineWidth(c.borders[1]);
				box.getBottomPen().setLineWidth(c.borders[2]);
				box.getRightPen().setLineWidth(c.borders[3]);
			}
			box.setTopPadding(c.paddings[0]);
			box.setLeftPadding(c.paddings[1]);
			box.setBottomPadding(c.paddings[2]);
			box.setRightPadding(c.paddings[3]);

			page.addElement(element);
		}
		print.addPage(page);

		SimpleHtmlReportConfiguration configuration = new SimpleHtmlReportConfiguration();
		configuration.setEmbedImage(true);
		configuration.setBorderCollapse(borderCollapse);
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
	 * The paddings written in a cell style, top, left, bottom, right, in report pixels; 0 for a side without one.
	 *
	 * @param scale the CSS length the exporter writes one report pixel as
	 */
	private static double[] paddings(String style, double scale)
	{
		double[] paddings = new double[SIDES.length];
		Matcher matcher = PADDING.matcher(style);
		while (matcher.find())
		{
			double value = Double.parseDouble(matcher.group(2)) / scale;
			String side = matcher.group(1);
			for (int i = 0; i < SIDES.length; i++)
			{
				if (side == null || side.equals(SIDES[i]))
				{
					paddings[i] = value;
				}
			}
		}
		return paddings;
	}
}
