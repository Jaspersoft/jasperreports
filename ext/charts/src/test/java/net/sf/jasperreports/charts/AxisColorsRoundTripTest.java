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
package net.sf.jasperreports.charts;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.Axis;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.Plot;
import org.jfree.chart.plot.XYPlot;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.design.JRDesignBar3DPlot;
import net.sf.jasperreports.charts.design.JRDesignCandlestickPlot;
import net.sf.jasperreports.charts.design.JRDesignHighLowPlot;
import net.sf.jasperreports.charts.design.JRDesignTimeSeriesPlot;
import net.sf.jasperreports.engine.JRElement;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRReport;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.xml.JRXmlLoader;
import net.sf.jasperreports.engine.xml.JRXmlWriter;

/**
 * Checks that the 6 axis colors of time series, high-low, candlestick and 3D bar plots
 * survive every stage: JRXML loading, JRXML writing, compilation and fill
 * (the colors that end up on the JFreeChart axes).
 * <p>
 * Every color in the test report is distinct, so a value read from the wrong getter
 * (for example the axis line color taken from the tick label color) fails the test.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
@SuppressWarnings("deprecation") // JRDesignBar3DPlot is deprecated but still supported and covered by the fix

public class AxisColorsRoundTripTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/AxisColorsReport.jrxml";

	// colors for the time axis (or category axis for bar3D)
	private static final Color DOMAIN_LABEL = Color.decode("#110000");
	private static final Color DOMAIN_TICK_LABEL = Color.decode("#220000");
	private static final Color DOMAIN_LINE = Color.decode("#330000");
	// colors for the value axis
	private static final Color VALUE_LABEL = Color.decode("#004400");
	private static final Color VALUE_TICK_LABEL = Color.decode("#005500");
	private static final Color VALUE_LINE = Color.decode("#006600");

	private JasperDesign design;

	@BeforeClass
	public void loadDesign() throws Exception
	{
		try (InputStream is = getClass().getClassLoader().getResourceAsStream(REPORT))
		{
			assertNotNull(is, "test report not found: " + REPORT);
			design = JRXmlLoader.load(is);
		}
	}

	@DataProvider(name = "charts")
	public Object[][] charts()
	{
		return new Object[][] {
			{"timeSeries", JRDesignTimeSeriesPlot.class},
			{"highLow", JRDesignHighLowPlot.class},
			{"candlestick", JRDesignCandlestickPlot.class},
			{"bar3D", JRDesignBar3DPlot.class},
		};
	}

	@Test(dataProvider = "charts")
	public void jrxmlLoadKeepsAxisColors(String key, Class<?> designPlotClass)
	{
		JRChartPlot plot = getPlot(design, key);
		assertTrue(designPlotClass.isInstance(plot),
				key + ": expected " + designPlotClass.getName() + " but got " + plot.getClass().getName());
		assertPlotColors(key, plot);
	}

	@Test(dataProvider = "charts")
	public void jrxmlWriteAndReloadKeepsAxisColors(String key, Class<?> designPlotClass) throws JRException
	{
		String xml = JRXmlWriter.writeReport(design, "UTF-8");
		JasperDesign reloaded = JRXmlLoader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		assertPlotColors(key, getPlot(reloaded, key));
	}

	@Test(dataProvider = "charts")
	public void compileKeepsAxisColors(String key, Class<?> designPlotClass) throws JRException
	{
		JasperReport report = JasperCompileManager.compileReport(design);
		assertPlotColors(key, getPlot(report, key));
	}

	@Test(dataProvider = "charts")
	public void fillAppliesAxisColors(String key, Class<?> designPlotClass) throws JRException
	{
		JasperReport report = JasperCompileManager.compileReport(design);
		CapturingChartCustomizer.clear();
		JasperFillManager.fillReport(report, new HashMap<>(), new JRMapCollectionDataSource(createData()));

		JFreeChart chart = CapturingChartCustomizer.getChart(key);
		assertNotNull(chart, key + ": chart customizer was not called");

		Plot plot = chart.getPlot();
		Axis domainAxis;
		Axis rangeAxis;
		if (plot instanceof XYPlot)
		{
			domainAxis = ((XYPlot) plot).getDomainAxis();
			rangeAxis = ((XYPlot) plot).getRangeAxis();
		}
		else if (plot instanceof CategoryPlot)
		{
			domainAxis = ((CategoryPlot) plot).getDomainAxis();
			rangeAxis = ((CategoryPlot) plot).getRangeAxis();
		}
		else
		{
			throw new AssertionError(key + ": unexpected plot type " + plot.getClass().getName());
		}

		assertEquals(domainAxis.getLabelPaint(), DOMAIN_LABEL, key + ": domain axis label paint");
		assertEquals(domainAxis.getTickLabelPaint(), DOMAIN_TICK_LABEL, key + ": domain axis tick label paint");
		assertEquals(domainAxis.getAxisLinePaint(), DOMAIN_LINE, key + ": domain axis line paint");
		assertEquals(domainAxis.getTickMarkPaint(), DOMAIN_LINE, key + ": domain axis tick mark paint");
		assertEquals(rangeAxis.getLabelPaint(), VALUE_LABEL, key + ": value axis label paint");
		assertEquals(rangeAxis.getTickLabelPaint(), VALUE_TICK_LABEL, key + ": value axis tick label paint");
		assertEquals(rangeAxis.getAxisLinePaint(), VALUE_LINE, key + ": value axis line paint");
		assertEquals(rangeAxis.getTickMarkPaint(), VALUE_LINE, key + ": value axis tick mark paint");
	}

	private static JRChartPlot getPlot(JRReport report, String key)
	{
		JRElement element = report.getSummary().getElementByKey(key);
		assertNotNull(element, "chart not found: " + key);
		assertTrue(element instanceof JRChart, key + " is not a chart: " + element.getClass().getName());
		JRChartPlot plot = ((JRChart) element).getPlot();
		assertNotNull(plot, key + ": no plot");
		return plot;
	}

	private static void assertPlotColors(String key, JRChartPlot plot)
	{
		if (plot instanceof JRTimeAxisFormat)
		{
			JRTimeAxisFormat time = (JRTimeAxisFormat) plot;
			assertEquals(time.getOwnTimeAxisLabelColor(), DOMAIN_LABEL, key + ": timeAxisLabelColor");
			assertEquals(time.getOwnTimeAxisTickLabelColor(), DOMAIN_TICK_LABEL, key + ": timeAxisTickLabelColor");
			assertEquals(time.getOwnTimeAxisLineColor(), DOMAIN_LINE, key + ": timeAxisLineColor");
		}
		else if (plot instanceof JRCategoryAxisFormat)
		{
			JRCategoryAxisFormat category = (JRCategoryAxisFormat) plot;
			assertEquals(category.getOwnCategoryAxisLabelColor(), DOMAIN_LABEL, key + ": categoryAxisLabelColor");
			assertEquals(category.getOwnCategoryAxisTickLabelColor(), DOMAIN_TICK_LABEL, key + ": categoryAxisTickLabelColor");
			assertEquals(category.getOwnCategoryAxisLineColor(), DOMAIN_LINE, key + ": categoryAxisLineColor");
		}
		else
		{
			throw new AssertionError(key + ": plot has no time or category axis: " + plot.getClass().getName());
		}

		assertTrue(plot instanceof JRValueAxisFormat, key + ": plot has no value axis");
		JRValueAxisFormat value = (JRValueAxisFormat) plot;
		assertEquals(value.getOwnValueAxisLabelColor(), VALUE_LABEL, key + ": valueAxisLabelColor");
		assertEquals(value.getOwnValueAxisTickLabelColor(), VALUE_TICK_LABEL, key + ": valueAxisTickLabelColor");
		assertEquals(value.getOwnValueAxisLineColor(), VALUE_LINE, key + ": valueAxisLineColor");
	}

	private static Collection<Map<String, ?>> createData()
	{
		List<Map<String, ?>> rows = new ArrayList<>();
		Calendar calendar = Calendar.getInstance();
		calendar.clear();
		calendar.set(2026, Calendar.JANUARY, 1);
		for (int i = 0; i < 5; i++)
		{
			Map<String, Object> row = new HashMap<>();
			row.put("series", "S1");
			row.put("category", "C" + i);
			row.put("date", calendar.getTime());
			row.put("value", 10d + i);
			rows.add(row);
			calendar.add(Calendar.DAY_OF_MONTH, 1);
		}
		return rows;
	}
}
