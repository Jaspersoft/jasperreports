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
package net.sf.jasperreports.parts;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;

/**
 * Tests that delayed (report/group evaluated) book parts whose print when expression
 * evaluates to false do not prevent the following parts from being output.
 *
 * See https://github.com/Jaspersoft/jasperreports/issues/619
 */
public class DelayedPartPrintWhenTest
{

	private static final String PART_REPORT_TEMPLATE =
		"<jasperReport name=\"Part%1$s\" language=\"java\" pageWidth=\"595\" pageHeight=\"842\""
		+ " whenNoDataType=\"AllSectionsNoDetail\" columnWidth=\"555\" leftMargin=\"20\" rightMargin=\"20\" topMargin=\"20\" bottomMargin=\"20\">"
		+ "<title height=\"30\">"
		+ "<element kind=\"staticText\" x=\"0\" y=\"0\" width=\"200\" height=\"30\"><text><![CDATA[%1$s]]></text></element>"
		+ "</title>"
		+ "</jasperReport>";

	private static final String BOOK_REPORT =
		"<jasperReport name=\"Book\" language=\"java\" pageWidth=\"595\" pageHeight=\"842\" sectionType=\"Part\""
		+ " columnWidth=\"555\" leftMargin=\"20\" rightMargin=\"20\" topMargin=\"20\" bottomMargin=\"20\">"
		+ "<parameter name=\"PrintFirst\" class=\"java.lang.Boolean\"/>"
		+ "<parameter name=\"PrintSecond\" class=\"java.lang.Boolean\"/>"
		+ "<parameter name=\"First\" class=\"net.sf.jasperreports.engine.JasperReport\"/>"
		+ "<parameter name=\"Second\" class=\"net.sf.jasperreports.engine.JasperReport\"/>"
		+ "<parameter name=\"Content\" class=\"net.sf.jasperreports.engine.JasperReport\"/>"
		+ "<parameter name=\"End\" class=\"net.sf.jasperreports.engine.JasperReport\"/>"
		+ "<group name=\"cover\">"
		+ "<groupHeader>"
		+ "<part evaluationTime=\"Report\">"
		+ "<printWhenExpression><![CDATA[$P{PrintFirst}]]></printWhenExpression>"
		+ "<component kind=\"subreportPart\"><expression><![CDATA[$P{First}]]></expression></component>"
		+ "</part>"
		+ "<part evaluationTime=\"Report\">"
		+ "<printWhenExpression><![CDATA[$P{PrintSecond}]]></printWhenExpression>"
		+ "<component kind=\"subreportPart\"><expression><![CDATA[$P{Second}]]></expression></component>"
		+ "</part>"
		+ "</groupHeader>"
		+ "<groupFooter>"
		+ "<part><component kind=\"subreportPart\"><expression><![CDATA[$P{End}]]></expression></component></part>"
		+ "</groupFooter>"
		+ "</group>"
		+ "<detail>"
		+ "<part><component kind=\"subreportPart\"><expression><![CDATA[$P{Content}]]></expression></component></part>"
		+ "</detail>"
		+ "</jasperReport>";

	private JasperReport bookReport;
	private Map<String, JasperReport> partReports;

	@BeforeClass
	public void compileReports() throws JRException
	{
		bookReport = compile(BOOK_REPORT);

		partReports = new HashMap<>();
		for (String name : new String[] {"First", "Second", "Content", "End"})
		{
			partReports.put(name, compile(String.format(PART_REPORT_TEMPLATE, name)));
		}
	}

	private static JasperReport compile(String jrxml) throws JRException
	{
		return JasperCompileManager.compileReport(
				new ByteArrayInputStream(jrxml.getBytes(StandardCharsets.UTF_8)));
	}

	@DataProvider
	public Object[][] printWhenCombinations()
	{
		return new Object[][] {
			{true, true, Arrays.asList("First", "Second", "Content", "End")},
			{false, true, Arrays.asList("Second", "Content", "End")},
			{true, false, Arrays.asList("First", "Content", "End")},
			{false, false, Arrays.asList("Content", "End")},
		};
	}

	@Test(dataProvider = "printWhenCombinations")
	public void delayedPartsPrintWhen(boolean printFirst, boolean printSecond,
			List<String> expectedPages) throws JRException
	{
		Map<String, Object> params = new HashMap<>(partReports);
		params.put("PrintFirst", printFirst);
		params.put("PrintSecond", printSecond);
		params.put(JRParameter.REPORT_DATA_SOURCE, new JREmptyDataSource(1));

		JasperPrint print = JasperFillManager.fillReport(bookReport, params);
		Assert.assertEquals(pageTexts(print), expectedPages);
	}

	private static List<String> pageTexts(JasperPrint print)
	{
		List<String> texts = new ArrayList<>();
		for (JRPrintPage page : print.getPages())
		{
			StringBuilder pageText = new StringBuilder();
			for (JRPrintElement element : page.getElements())
			{
				if (element instanceof JRPrintText)
				{
					pageText.append(((JRPrintText) element).getFullText());
				}
			}
			texts.add(pageText.toString());
		}
		return texts;
	}
}
