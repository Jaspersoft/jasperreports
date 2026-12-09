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
package net.sf.jasperreports.charts.fill;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.ThermometerPlot;
import org.jfree.chart.plot.dial.DialPlot;
import org.jfree.chart.plot.dial.StandardDialScale;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.CapturingChartCustomizer;
import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.charts.design.JRDesignChart;
import net.sf.jasperreports.charts.design.JRDesignMeterPlot;
import net.sf.jasperreports.charts.design.JRDesignThermometerPlot;
import net.sf.jasperreports.charts.type.ValueLocationEnum;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JasperDesign;

/**
 * Tests for {@link DefaultChartTheme} on inputs that used to crash the fill:
 * thermometers without a value location (M2), dial meters without a tick color (M3)
 * and invalid or small-range axis tick properties (M6).
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class DefaultChartThemeTest
{
	private static final double DELTA = 1e-9;

	@BeforeMethod
	public void clearCapturedCharts()
	{
		CapturingChartCustomizer.clear();
	}

	// M2

	@DataProvider(name = "valueLocations")
	public Object[][] valueLocations()
	{
		return new Object[][] {
			// no value location defaults to the bulb
			{null, ThermometerPlot.BULB},
			{ValueLocationEnum.BULB, ThermometerPlot.BULB},
			{ValueLocationEnum.LEFT, ThermometerPlot.LEFT},
			{ValueLocationEnum.RIGHT, ThermometerPlot.RIGHT},
			{ValueLocationEnum.NONE, ThermometerPlot.NONE},
		};
	}

	@Test(dataProvider = "valueLocations")
	public void thermometerValueLocation(ValueLocationEnum valueLocation, int expectedLocation) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign("net/sf/jasperreports/charts/fill/ThermometerChartReport.jrxml");
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, "thermometer");
		((JRDesignThermometerPlot) chart.getPlot()).setValueLocation(valueLocation);

		ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		ThermometerPlot plot = (ThermometerPlot) getCapturedChart("thermometer").getPlot();
		assertEquals(plot.getValueLocation(), expectedLocation, "value location");
	}

	// M3

	@Test
	public void dialMeterWithoutTickColor() throws Exception
	{
		StandardDialScale scale = fillDial(null);
		// the JFreeChart defaults are kept
		assertNotNull(scale.getMajorTickPaint(), "major tick paint");
		assertNotNull(scale.getMinorTickPaint(), "minor tick paint");
	}

	@Test
	public void dialMeterWithTickColor() throws Exception
	{
		StandardDialScale scale = fillDial(Color.BLUE);
		assertEquals(scale.getMajorTickPaint(), Color.BLUE, "major tick paint");
		assertEquals(scale.getMinorTickPaint(), Color.BLUE, "minor tick paint");
	}

	private StandardDialScale fillDial(Color tickColor) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign("net/sf/jasperreports/charts/fill/DialMeterChartReport.jrxml");
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, "dial");
		((JRDesignMeterPlot) chart.getPlot()).setTickColor(tickColor);

		ChartsTestUtil.fill(design, new JREmptyDataSource(1));

		DialPlot plot = (DialPlot) getCapturedChart("dial").getPlot();
		return (StandardDialScale) plot.getScale(0);
	}

	// M6

	@DataProvider(name = "tickUnits")
	public Object[][] tickUnits()
	{
		return new Object[][] {
			// tick count 0 used to throw ArithmeticException; now the automatic tick units are used
			{"0", null, new double[] {10, 20, 30}, null},
			// tick count larger than the axis range used to give a 0 tick unit (IllegalArgumentException)
			{"5", null, new double[] {1, 2, 3}, 5},
			// an axis range shorter than 1 used to ignore the tick count
			{"4", null, new double[] {0.1, 0.2, 0.3}, 4},
			// the tick unit is no longer rounded down by integer division
			{"3", null, new double[] {10, 20, 30}, 3},
			// a tick interval that is not positive used to throw IllegalArgumentException
			{null, "0", new double[] {10, 20, 30}, null},
			{null, "-5", new double[] {10, 20, 30}, null},
			// a valid tick interval is still applied
			{null, "5", new double[] {10, 20, 30}, -5},
		};
	}

	/**
	 * @param expected <code>null</code> for automatic tick units, a positive tick count
	 * for a tick unit of (axis range / count), or a negative value for a fixed tick unit of -value
	 */
	@Test(dataProvider = "tickUnits")
	public void rangeAxisTickUnits(String tickCount, String tickInterval, double[] values, Integer expected) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign("net/sf/jasperreports/charts/fill/BarTickUnitsReport.jrxml");
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, "bar");
		if (tickCount != null)
		{
			chart.getPropertiesMap().setProperty(DefaultChartTheme.PROPERTY_RANGE_AXIS_TICK_COUNT, tickCount);
		}
		if (tickInterval != null)
		{
			chart.getPropertiesMap().setProperty(DefaultChartTheme.PROPERTY_RANGE_AXIS_TICK_INTERVAL, tickInterval);
		}

		List<Map<String, ?>> rows = new ArrayList<>();
		for (int i = 0; i < values.length; i++)
		{
			Map<String, Object> row = new HashMap<>();
			row.put("category", "C" + i);
			row.put("value", values[i]);
			rows.add(row);
		}
		ChartsTestUtil.fill(design, new JRMapCollectionDataSource(rows));

		NumberAxis axis = (NumberAxis) ((CategoryPlot) getCapturedChart("bar").getPlot()).getRangeAxis();
		if (expected == null)
		{
			assertTrue(axis.isAutoTickUnitSelection(), "automatic tick units expected");
		}
		else
		{
			assertFalse(axis.isAutoTickUnitSelection(), "fixed tick unit expected");
			double expectedSize = expected > 0 ? axis.getRange().getLength() / expected : -expected;
			assertTrue(axis.getTickUnit().getSize() > 0, "tick unit must be positive");
			assertEquals(axis.getTickUnit().getSize(), expectedSize, DELTA, "tick unit");
		}
	}

	private static JFreeChart getCapturedChart(String key)
	{
		JFreeChart chart = CapturingChartCustomizer.getChart(key);
		assertNotNull(chart, key + ": chart customizer was not called");
		return chart;
	}
}
