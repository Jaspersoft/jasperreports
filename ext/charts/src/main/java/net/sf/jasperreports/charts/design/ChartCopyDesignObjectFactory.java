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
package net.sf.jasperreports.charts.design;

import net.sf.jasperreports.charts.ChartCopyObjectFactory;
import net.sf.jasperreports.charts.JRChart;
import net.sf.jasperreports.charts.JRItemLabel;

/**
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public class ChartCopyDesignObjectFactory implements ChartCopyObjectFactory
{
	
	private static final ChartCopyDesignObjectFactory INSTANCE = new ChartCopyDesignObjectFactory();
	
	public static ChartCopyDesignObjectFactory instance()
	{
		return INSTANCE;
	}

	@Override
	public JRItemLabel copyItemLabel(JRItemLabel itemLabel, JRChart chart)
	{
		return new JRDesignItemLabel(itemLabel, chart);
	}

}
