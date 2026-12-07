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
import static org.testng.Assert.assertNotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.PiePlot;
import org.jfree.data.general.PieDataset;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.CapturingChartCustomizer;
import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.charts.design.JRDesignChart;
import net.sf.jasperreports.charts.design.JRDesignPieDataset;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JasperDesign;

/**
 * Tests that pie datasets accept null values (M5): null values are left out of the total,
 * the max count and min percentage computations and the "Other" slice.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class JRFillPieDatasetTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/fill/PieNullValuesReport.jrxml";
	private static final double DELTA = 1e-9;

	@BeforeMethod
	public void clearCapturedCharts()
	{
		CapturingChartCustomizer.clear();
	}

	@DataProvider(name = "pies")
	public Object[][] pies()
	{
		// data: A=10, B=null, C=5, D=1, E=1
		Object[] data = {"A", 10d, "B", null, "C", 5d, "D", 1d, "E", 1d};
		return new Object[][] {
			// no grouping: all keys kept, B with a null value
			{data, null, null, slices("A", 10d, "B", null, "C", 5d, "D", 1d, "E", 1d)},
			// max count 2: the two largest values are kept, D and E go to "Other"
			{data, 2, null, slices("A", 10d, "B", null, "C", 5d, "Other", 2d)},
			// min percentage 10 (1.7 of 17): D and E go to "Other"
			{data, null, 10f, slices("A", 10d, "B", null, "C", 5d, "Other", 2d)},
			// only null values: max count is ignored, keys kept with null values
			{new Object[] {"X", null, "Y", null}, 1, null, slices("X", null, "Y", null)},
			// max count equal to the number of non-null values
			{data, 4, null, slices("A", 10d, "B", null, "C", 5d, "D", 1d, "E", 1d)},
		};
	}

	@Test(dataProvider = "pies")
	public void pieWithNullValues(Object[] data, Integer maxCount, Float minPercentage, Map<String, Double> expected) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign(REPORT);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, "pie");
		JRDesignPieDataset dataset = (JRDesignPieDataset) chart.getDataset();
		dataset.setMaxCount(maxCount);
		dataset.setMinPercentage(minPercentage);

		List<Map<String, ?>> rows = new ArrayList<>();
		for (int i = 0; i < data.length; i += 2)
		{
			Map<String, Object> row = new HashMap<>();
			row.put("key", data[i]);
			row.put("value", data[i + 1]);
			rows.add(row);
		}
		ChartsTestUtil.fill(design, new JRMapCollectionDataSource(rows));

		JFreeChart jfreeChart = CapturingChartCustomizer.getChart("pie");
		assertNotNull(jfreeChart, "chart customizer was not called");
		PieDataset pieDataset = ((PiePlot) jfreeChart.getPlot()).getDataset();

		Map<String, Double> actual = new LinkedHashMap<>();
		for (Object key : pieDataset.getKeys())
		{
			Number value = pieDataset.getValue((Comparable) key);
			actual.put((String) key, value == null ? null : value.doubleValue());
		}
		assertEquals(actual.keySet().toString(), expected.keySet().toString(), "pie keys");
		for (Map.Entry<String, Double> entry : expected.entrySet())
		{
			Double value = actual.get(entry.getKey());
			if (entry.getValue() == null)
			{
				assertEquals(value, null, "value of " + entry.getKey());
			}
			else
			{
				assertNotNull(value, "value of " + entry.getKey());
				assertEquals(value.doubleValue(), entry.getValue().doubleValue(), DELTA, "value of " + entry.getKey());
			}
		}
	}

	private static Map<String, Double> slices(Object... keysAndValues)
	{
		Map<String, Double> slices = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2)
		{
			slices.put((String) keysAndValues[i], (Double) keysAndValues[i + 1]);
		}
		return slices;
	}
}
