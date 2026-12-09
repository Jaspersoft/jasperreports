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
package net.sf.jasperreports.charts.util;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.JRPieSeries;
import net.sf.jasperreports.charts.design.JRDesignChart;
import net.sf.jasperreports.charts.design.JRDesignPieDataset;
import net.sf.jasperreports.charts.design.JRDesignPieSeries;
import net.sf.jasperreports.charts.ChartsTestUtil;
import net.sf.jasperreports.engine.design.JRDesignExpression;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.util.JRApiWriter;

/**
 * Tests that the Java API source writer handles pie datasets with any number of series (M10),
 * including none.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class ChartsApiWriterTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/util/PieApiWriterReport.jrxml";
	private static final String SERIES_DECLARATION = "= new JRDesignPieSeries();";

	@DataProvider(name = "seriesCounts")
	public Object[][] seriesCounts()
	{
		return new Object[][] {{0}, {1}, {2}, {3}};
	}

	@Test(dataProvider = "seriesCounts")
	public void writePieDataset(int seriesCount) throws Exception
	{
		JasperDesign design = ChartsTestUtil.loadDesign(REPORT);
		JRDesignChart chart = (JRDesignChart) ChartsTestUtil.getSummaryElement(design, "pie");
		JRDesignPieDataset dataset = (JRDesignPieDataset) chart.getDataset();

		// the report has one series: remove it or add more
		for (JRPieSeries series : dataset.getSeries())
		{
			dataset.removePieSeries(series);
		}
		for (int i = 0; i < seriesCount; i++)
		{
			JRDesignPieSeries series = new JRDesignPieSeries();
			series.setKeyExpression(new JRDesignExpression("\"key" + i + "\""));
			series.setValueExpression(new JRDesignExpression("$F{value}"));
			dataset.addPieSeries(series);
		}
		assertEquals(dataset.getSeries().length, seriesCount, "series in design");

		String source = JRApiWriter.writeReport(design);

		assertNotNull(source, "no source written");
		assertTrue(source.contains("new JRDesignPieDataset("), "pie dataset not written");
		assertEquals(count(source, SERIES_DECLARATION), seriesCount, "pie series written");
		for (int i = 0; i < seriesCount; i++)
		{
			assertTrue(source.contains("key" + i), "series " + i + " key expression not written");
		}
	}

	private static int count(String text, String part)
	{
		int count = 0;
		for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + part.length()))
		{
			count++;
		}
		return count;
	}
}
