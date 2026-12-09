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
package net.sf.jasperreports.components.spiderchart;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.SpiderWebPlot;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.design.JRDesignComponentElement;
import net.sf.jasperreports.engine.design.JRDesignExpression;
import net.sf.jasperreports.engine.design.JasperDesign;

/**
 * Tests that the spider chart max value expression accepts any {@link Number} (M4),
 * not only a {@link Double}.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class FillSpiderChartTest
{
	private static final String REPORT = "net/sf/jasperreports/components/spiderchart/SpiderMaxValueReport.jrxml";
	private static final double DELTA = 1e-9;

	@BeforeMethod
	public void clearCapturedChart()
	{
		CapturingSpiderChartCustomizer.clear();
	}

	@DataProvider(name = "maxValues")
	public Object[][] maxValues()
	{
		return new Object[][] {
			{"10d", 10d},
			{"100", 100d},
			{"Float.valueOf(2.5f)", 2.5d},
			{"Long.valueOf(50L)", 50d},
			{"new java.math.BigDecimal(\"7.5\")", 7.5d},
		};
	}

	@Test(dataProvider = "maxValues")
	public void maxValueExpressionAcceptsAnyNumber(String expression, double expectedMaxValue) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign(REPORT);
		JRDesignComponentElement element = (JRDesignComponentElement) ChartsTestUtil.getSummaryElement(design, "spider");
		SpiderChartComponent component = (SpiderChartComponent) element.getComponent();
		((StandardSpiderPlot) component.getPlot()).setMaxValueExpression(new JRDesignExpression(expression));

		List<Map<String, ?>> rows = new ArrayList<>();
		for (int i = 0; i < 3; i++)
		{
			Map<String, Object> row = new HashMap<>();
			row.put("category", "C" + i);
			row.put("value", 1d + i);
			rows.add(row);
		}
		ChartsTestUtil.fill(design, new JRMapCollectionDataSource(rows));

		JFreeChart chart = CapturingSpiderChartCustomizer.getLastChart();
		assertNotNull(chart, "spider chart customizer was not called");
		assertEquals(((SpiderWebPlot) chart.getPlot()).getMaxValue(), expectedMaxValue, DELTA, "max value");
	}
}
