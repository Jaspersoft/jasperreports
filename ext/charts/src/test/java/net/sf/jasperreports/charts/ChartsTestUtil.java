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

import static org.testng.Assert.assertNotNull;

import java.io.InputStream;
import java.util.HashMap;

import net.sf.jasperreports.engine.JRDataSource;
import net.sf.jasperreports.engine.JRElement;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.xml.JRXmlLoader;

/**
 * Helper methods shared by the chart tests.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public final class ChartsTestUtil
{
	private ChartsTestUtil()
	{
	}

	/**
	 * Loads a JRXML report design from the test classpath.
	 */
	public static JasperDesign loadDesign(String resource) throws Exception
	{
		try (InputStream is = ChartsTestUtil.class.getClassLoader().getResourceAsStream(resource))
		{
			assertNotNull(is, "test report not found: " + resource);
			return JRXmlLoader.load(is);
		}
	}

	/**
	 * Compiles and fills a report design.
	 */
	public static JasperPrint fill(JasperDesign design, JRDataSource dataSource) throws Exception
	{
		return JasperFillManager.fillReport(JasperCompileManager.compileReport(design), new HashMap<>(), dataSource);
	}

	/**
	 * Returns the element with the given key from the summary band.
	 */
	public static JRElement getSummaryElement(JasperDesign design, String key)
	{
		JRElement element = design.getSummary().getElementByKey(key);
		assertNotNull(element, "element not found: " + key);
		return element;
	}
}
