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
package net.sf.jasperreports.charts.convert;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import net.sf.jasperreports.charts.JRChart;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRElement;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintRectangle;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintFrame;
import net.sf.jasperreports.engine.convert.ConvertVisitor;
import net.sf.jasperreports.engine.convert.ReportConverter;
import net.sf.jasperreports.engine.design.JRDesignFrame;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.xml.JRXmlLoader;

/**
 * Checks that charts converted for design previews are added to their parent frame exactly once,
 * and that the parent visitor still records the converted chart as its print element.
 *
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public class ChartsConvertVisitorTest
{
	private static final String REPORT = "net/sf/jasperreports/charts/convert/ConvertChartsReport.jrxml";

	private static final UUID BAND_CHART_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
	private static final UUID FRAME_UUID = UUID.fromString("22222222-2222-2222-2222-222222222222");
	private static final UUID FRAME_CHART_UUID = UUID.fromString("33333333-3333-3333-3333-333333333333");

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

	@Test
	public void chartInBandIsAddedOnce()
	{
		List<JRPrintElement> elements = allElements(convertReport());

		assertEquals(count(elements, JRPrintImage.class, BAND_CHART_UUID), 1, "chart images in band");
		assertEquals(count(elements, JRPrintRectangle.class, BAND_CHART_UUID), 1, "chart contours in band");
	}

	@Test
	public void chartInFrameIsAddedOnce()
	{
		List<JRPrintElement> elements = allElements(convertReport());

		JRPrintFrame frame = null;
		for (JRPrintElement element : elements)
		{
			if (element instanceof JRPrintFrame && FRAME_UUID.equals(element.getUUID()))
			{
				frame = (JRPrintFrame) element;
			}
		}
		assertNotNull(frame, "converted frame not found");

		assertEquals(count(frame.getElements(), JRPrintImage.class, FRAME_CHART_UUID), 1, "chart images in frame");
		assertEquals(count(frame.getElements(), JRPrintRectangle.class, FRAME_CHART_UUID), 1, "chart contours in frame");
		assertEquals(count(elements, JRPrintImage.class, FRAME_CHART_UUID), 1, "chart images in whole page");
	}

	@Test
	public void visitorWithParentFrameAddsChartOnceAndRecordsIt()
	{
		ReportConverter reportConverter = createReportConverter();
		JRBasePrintFrame parentFrame = new JRBasePrintFrame(reportConverter.getDefaultStyleProvider());
		ConvertVisitor visitor = new ConvertVisitor(reportConverter, parentFrame);

		JRPrintElement printElement = visitor.getVisitPrintElement(getChart("bandChart"));

		assertTrue(printElement instanceof JRPrintImage, "print element is not an image: " + printElement);
		assertEquals(printElement.getUUID(), BAND_CHART_UUID);
		assertEquals(count(parentFrame.getElements(), JRPrintImage.class, BAND_CHART_UUID), 1, "chart images in frame");
		assertSame(findFirst(parentFrame.getElements(), JRPrintImage.class, BAND_CHART_UUID), printElement);
	}

	@Test
	public void visitorWithoutParentFrameRecordsChart()
	{
		ConvertVisitor visitor = new ConvertVisitor(createReportConverter());

		JRPrintElement printElement = visitor.getVisitPrintElement(getChart("frameChart"));

		assertTrue(printElement instanceof JRPrintImage, "print element is not an image: " + printElement);
		assertEquals(printElement.getUUID(), FRAME_CHART_UUID);
	}

	private ReportConverter createReportConverter()
	{
		return new ReportConverter(DefaultJasperReportsContext.getInstance(), design, false);
	}

	private JasperPrint convertReport()
	{
		JasperPrint jasperPrint = createReportConverter().getJasperPrint();
		assertEquals(jasperPrint.getPages().size(), 1, "pages");
		return jasperPrint;
	}

	private JRChart getChart(String key)
	{
		JRElement element = design.getTitle().getElementByKey(key);
		if (element == null)
		{
			// look inside the frame
			JRDesignFrame frame = (JRDesignFrame) design.getTitle().getElementByKey("frame");
			element = frame.getElementByKey(key);
		}
		assertTrue(element instanceof JRChart, "chart not found: " + key);
		return (JRChart) element;
	}

	private static List<JRPrintElement> allElements(JasperPrint jasperPrint)
	{
		List<JRPrintElement> result = new ArrayList<>();
		collect(jasperPrint.getPages().get(0).getElements(), result);
		return result;
	}

	private static void collect(List<JRPrintElement> elements, List<JRPrintElement> result)
	{
		for (JRPrintElement element : elements)
		{
			result.add(element);
			if (element instanceof JRPrintFrame)
			{
				collect(((JRPrintFrame) element).getElements(), result);
			}
		}
	}

	private static int count(List<JRPrintElement> elements, Class<?> type, UUID uuid)
	{
		int count = 0;
		for (JRPrintElement element : elements)
		{
			if (type.isInstance(element) && uuid.equals(element.getUUID()))
			{
				count++;
			}
		}
		return count;
	}

	private static JRPrintElement findFirst(List<JRPrintElement> elements, Class<?> type, UUID uuid)
	{
		for (JRPrintElement element : elements)
		{
			if (type.isInstance(element) && uuid.equals(element.getUUID()))
			{
				return element;
			}
		}
		return null;
	}
}
