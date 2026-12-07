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

import org.jfree.chart.JFreeChart;

import net.sf.jasperreports.components.charts.ChartComponent;
import net.sf.jasperreports.components.charts.ChartCustomizer;

/**
 * Test spider chart customizer that records the last JFreeChart created at fill time.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class CapturingSpiderChartCustomizer implements ChartCustomizer
{
	private static volatile JFreeChart lastChart;

	@Override
	public void customize(JFreeChart chart, ChartComponent chartComponent)
	{
		lastChart = chart;
	}

	public static JFreeChart getLastChart()
	{
		return lastChart;
	}

	public static void clear()
	{
		lastChart = null;
	}
}
