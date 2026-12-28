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
package net.sf.jasperreports.engine.export.ooxml;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Document;

import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.export.ExcelAbstractExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleXlsxMetadataReportConfiguration;
import net.sf.jasperreports.export.XlsReportConfiguration;

/**
 * Tests that the XLSX metadata exporter closes each sheet when several reports are exported into one workbook,
 * with and without one page per sheet, and that each sheet gets the configuration of its own report.
 * <p>
 * The first report is password protected through a report property and the second is not, so the sheet
 * protection the sheet footer writes shows whose configuration the sheet was closed with.
 */
public class XlsxMetadataMultipleReportsTest
{
	private static final String PASSWORD = "<PASSWORD>";

	@DataProvider
	public Object[][] onePagePerSheet()
	{
		return new Object[][] {{false}, {true}};
	}

	@Test(dataProvider = "onePagePerSheet")
	public void sheetsClosed(boolean onePagePerSheet) throws Exception
	{
		JasperPrint first = createPrint("first");
		first.setProperty(XlsReportConfiguration.PROPERTY_PASSWORD, PASSWORD);
		JasperPrint second = createPrint("second");

		XlsxMetadataExporter exporter = new XlsxMetadataExporter(DefaultJasperReportsContext.getInstance());
		exporter.setExporterInput(SimpleExporterInput.getInstance(Arrays.asList(first, second)));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		SimpleXlsxMetadataReportConfiguration configuration = new SimpleXlsxMetadataReportConfiguration();
		configuration.setColumnNames(new String[] {"c0"});
		configuration.setOnePagePerSheet(onePagePerSheet);
		exporter.setConfiguration(configuration);
		exporter.exportReport();

		Map<String, byte[]> sheets = readSheets(out.toByteArray());
		Assert.assertEquals(sheets.keySet(), new TreeSet<>(Arrays.asList(
			"xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml")), "sheets");

		Document firstSheet = parse(sheets.get("xl/worksheets/sheet1.xml"));
		Document secondSheet = parse(sheets.get("xl/worksheets/sheet2.xml"));
		Assert.assertEquals(firstSheet.getElementsByTagName("sheetProtection").getLength(), 1,
			"protection of the first report's sheet");
		Assert.assertEquals(secondSheet.getElementsByTagName("sheetProtection").getLength(), 0,
			"protection of the second report's sheet");
	}

	private static JasperPrint createPrint(String name)
	{
		JasperPrint print = new JasperPrint();
		print.setName(name);
		print.setPageWidth(60);
		print.setPageHeight(20);
		JRBasePrintPage page = new JRBasePrintPage();
		JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
		text.setWidth(60);
		text.setHeight(20);
		text.setText(name);
		text.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_COLUMN_NAME, "c0");
		page.addElement(text);
		print.addPage(page);
		return print;
	}

	private static Map<String, byte[]> readSheets(byte[] data) throws IOException
	{
		Map<String, byte[]> sheets = new TreeMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data)))
		{
			for (ZipEntry entry; (entry = zip.getNextEntry()) != null;)
			{
				if (entry.getName().startsWith("xl/worksheets/sheet"))
				{
					sheets.put(entry.getName(), readAll(zip));
				}
			}
		}
		return sheets;
	}

	private static Document parse(byte[] xml) throws Exception
	{
		// a sheet that is cut off or empty fails here
		return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml));
	}

	private static byte[] readAll(InputStream in) throws IOException
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		for (int n; (n = in.read(buffer)) > 0;)
		{
			bytes.write(buffer, 0, n);
		}
		return bytes.toByteArray();
	}
}
