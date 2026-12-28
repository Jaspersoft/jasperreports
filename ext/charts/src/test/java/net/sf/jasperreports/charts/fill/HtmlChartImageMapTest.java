/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * http://www.jaspersoft.com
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
package net.sf.jasperreports.charts.fill;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.charts.JRChart;
import net.sf.jasperreports.charts.design.JRDesignChart;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRLineBox;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.export.HtmlExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;

/**
 * Tests that the HTML image map of a draw chart lines up with the chart, which is drawn in the element less its
 * padding. The expected areas are those of the same chart rendered as an image at fill time, which lays out its
 * areas for that same area, so that both maps are written from areas computed independently.
 */
public class HtmlChartImageMapTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/fill/HtmlChartImageMapReport.jrxml";
	private static final String CHART_KEY = "chart";

	// the coordinates are whole report pixels, rounded independently in each chart
	private static final int COORDINATE_TOLERANCE = 1;

	private static final Pattern AREA_PATTERN =
		Pattern.compile("<area shape=\"(\\w+)\" coords=\"([^\"]*)\" href=\"([^\"]*)\"");

	@DataProvider
	public Object[][] dpisAndPaddings()
	{
		return new Object[][] {
			{72, false},
			{72, true},
			{144, false},
			{144, true},
			};
	}

	@Test(dataProvider = "dpisAndPaddings")
	public void drawChartAreas(int reportDpi, boolean padded) throws Exception
	{
		String label = "dpi " + reportDpi + (padded ? ", padded" : "");

		Map<String, int[]> expected = getAreas(exportHtml(JRChart.RENDER_TYPE_IMAGE, reportDpi, padded));
		Map<String, int[]> actual = getAreas(exportHtml(JRChart.RENDER_TYPE_DRAW, reportDpi, padded));

		assertEquals(expected.keySet().size(), 3, label + ": image chart areas " + expected.keySet());
		assertEquals(actual.keySet(), expected.keySet(), label + ": draw chart areas");
		for (Map.Entry<String, int[]> entry : expected.entrySet())
		{
			int[] expectedCoords = entry.getValue();
			int[] actualCoords = actual.get(entry.getKey());
			String areaLabel = label + ": " + entry.getKey() + " " + Arrays.toString(actualCoords)
				+ " expected " + Arrays.toString(expectedCoords);
			assertEquals(actualCoords.length, expectedCoords.length, areaLabel);
			for (int i = 0; i < expectedCoords.length; i++)
			{
				assertTrue(Math.abs(actualCoords[i] - expectedCoords[i]) <= COORDINATE_TOLERANCE, areaLabel);
			}
		}
	}

	private static String exportHtml(String renderType, int reportDpi, boolean padded) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign(REPORT);
		design.setDpi(reportDpi);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, CHART_KEY);
		chart.setRenderType(renderType);
		if (padded)
		{
			// a different padding on each side, large enough that areas laid out for the whole element miss their bars
			JRLineBox box = chart.getLineBox();
			box.setLeftPadding(30);
			box.setRightPadding(50);
			box.setTopPadding(10);
			box.setBottomPadding(40);
		}
		JasperPrint jasperPrint = ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		StringBuilder html = new StringBuilder();
		HtmlExporter exporter = new HtmlExporter();
		exporter.setExporterInput(new SimpleExporterInput(jasperPrint));
		exporter.setExporterOutput(new SimpleHtmlExporterOutput(html));
		exporter.exportReport();
		return html.toString();
	}

	/**
	 * The rect areas of the page, by link.
	 */
	private static Map<String, int[]> getAreas(String html)
	{
		Map<String, int[]> areas = new TreeMap<>();
		Matcher matcher = AREA_PATTERN.matcher(html);
		while (matcher.find())
		{
			assertEquals(matcher.group(1), "rect", "area shape");
			int[] coords = Arrays.stream(matcher.group(2).split(",")).mapToInt(Integer::parseInt).toArray();
			int[] previous = areas.put(matcher.group(3), coords);
			assertEquals(previous, null, "area for " + matcher.group(3) + " written twice");
		}
		return areas;
	}
}
