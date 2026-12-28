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
package net.sf.jasperreports.engine.export;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.util.PaneInformation;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintFrame;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;
import net.sf.jasperreports.engine.export.ooxml.JRXlsxExporter;
import net.sf.jasperreports.engine.export.ooxml.XlsxMetadataExporter;
import net.sf.jasperreports.export.AbstractXlsReportConfiguration;
import net.sf.jasperreports.export.Exporter;
import net.sf.jasperreports.export.ExporterInput;
import net.sf.jasperreports.export.OutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleXlsMetadataReportConfiguration;
import net.sf.jasperreports.export.SimpleXlsReportConfiguration;
import net.sf.jasperreports.export.SimpleXlsxMetadataReportConfiguration;
import net.sf.jasperreports.export.SimpleXlsxReportConfiguration;
import net.sf.jasperreports.poi.export.JRXlsExporter;
import net.sf.jasperreports.poi.export.JRXlsMetadataExporter;

/**
 * Tests that the grid and metadata exporters for XLS and XLSX freeze the same pane from the configured freeze
 * row and column and the freeze edges that elements set: the configured row is the first unlocked row, numbered
 * from 1, an element edge replaces the configured freeze row or column, of several the furthest edge wins, and
 * each axis is decided on its own.
 * <p>
 * The report is a 3 &times; 3 grid of text elements, one per cell, so that every exporter puts the element
 * of row r and column c in sheet row r and sheet column c, also when the row's elements are in a frame. The metadata
 * exporters write no header row.
 */
public class ExcelFreezePaneTest
{
	private static final int CELL_WIDTH = 60;
	private static final int CELL_HEIGHT = 20;
	private static final String[] COLUMN_NAMES = {"c0", "c1", "c2"};

	private static final Pattern XLSX_PANE = Pattern.compile("<pane( xSplit=\"(\\d+)\")?( ySplit=\"(\\d+)\")?");

	private enum ExcelExporter
	{
		XLS, XLSX, XLS_METADATA, XLSX_METADATA;

		boolean isXlsx()
		{
			return this == XLSX || this == XLSX_METADATA;
		}
	}

	/**
	 * The column of an edge set on the frame that holds a row's elements, in cases with a framed row.
	 */
	private static final int FRAME = -1;

	/**
	 * An element freeze edge: the cell of the element, or {@link #FRAME} as its column, the property and its value.
	 */
	private static class Edge
	{
		final int row;
		final int column;
		final String property;
		final String value;

		Edge(int row, int column, String property, String value)
		{
			this.row = row;
			this.column = column;
			this.property = property;
			this.value = value;
		}
	}

	private static Edge rowEdge(int row, int column, String value)
	{
		return new Edge(row, column, ExcelAbstractExporter.PROPERTY_FREEZE_ROW_EDGE, value);
	}

	private static Edge columnEdge(int row, int column, String value)
	{
		return new Edge(row, column, ExcelAbstractExporter.PROPERTY_FREEZE_COLUMN_EDGE, value);
	}

	/**
	 * A test case: the configured freeze column and row, the element edges, and the expected numbers of frozen
	 * columns and rows.
	 */
	private static class Case
	{
		final String name;
		final String freezeColumn;
		final Integer freezeRow;
		final Edge[] edges;
		final int frozenColumns;
		final int frozenRows;
		int framedRow = -1;
		boolean elementWithoutColumnName;

		Case(String name, String freezeColumn, Integer freezeRow, int frozenColumns, int frozenRows, Edge... edges)
		{
			this.name = name;
			this.freezeColumn = freezeColumn;
			this.freezeRow = freezeRow;
			this.edges = edges;
			this.frozenColumns = frozenColumns;
			this.frozenRows = frozenRows;
		}

		/**
		 * Puts the elements of a row in a frame, as a frame with an element in each column.
		 */
		Case framed(int row)
		{
			framedRow = row;
			return this;
		}

		/**
		 * Adds, after the elements of row 1, an element without a column name that sets its column edge to the right,
		 * at the position of a fourth column.
		 */
		Case withElementWithoutColumnName()
		{
			elementWithoutColumnName = true;
			return this;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	private static final Case[] CASES = {
		new Case("none", null, null, 0, 0),
		new Case("element", null, null, 1, 1,
			rowEdge(1, 1, "Top"), columnEdge(1, 1, "Left")),
		// in element order the nearer edge comes last, so the last edge would freeze one column
		new Case("furthestColumnWins", null, null, 3, 0,
			columnEdge(0, 2, "Right"), columnEdge(1, 0, "Right")),
		// the two elements are on one row; the nearer edge is on the later element
		new Case("furthestRowWins", null, null, 0, 2,
			rowEdge(1, 0, "Bottom"), rowEdge(1, 1, "Top")),
		// a row edge alone keeps the configured column; XLS metadata used to clear it
		new Case("configuredColumnKept", "B", null, 1, 2,
			rowEdge(2, 0, "Top")),
		// an element edge replaces the configured column even when it is nearer
		new Case("elementReplacesConfiguredColumn", "C", null, 1, 0,
			columnEdge(0, 0, "Right")),
		// an edge at the first column freezes nothing, so it leaves the configured column
		new Case("edgeAtFirstColumnIgnored", "B", null, 1, 0,
			columnEdge(0, 0, "Left")),
		// the configured row is the first unlocked one, numbered from 1; the metadata exporters used to freeze one more
		new Case("configuredRow", null, 2, 0, 1),
		new Case("elementReplacesConfiguredRow", null, 3, 0, 1,
			rowEdge(1, 0, "Top")),
		// the edges of elements inside frames count; XLS metadata used to skip them
		new Case("edgesInsideFrame", null, null, 2, 2,
			rowEdge(1, 1, "Bottom"), columnEdge(1, 1, "Right")).framed(1),
		// the grid exporters lay frames out deep and never read a frame's own edges; XLS metadata used to
		new Case("frameEdgeIgnored", null, null, 0, 0,
			rowEdge(1, FRAME, "Bottom")).framed(1),
	};

	/**
	 * The case for the metadata exporters only: an element without a column name is not in their sheets, while the
	 * grid exporters give it a column of its own.
	 */
	private static final Case WITHOUT_COLUMN_NAME =
		new Case("columnEdgeWithoutColumnName", null, null, 0, 0).withElementWithoutColumnName();

	@DataProvider
	public Object[][] cases()
	{
		List<Object[]> cases = new ArrayList<>();
		for (ExcelExporter exporter : ExcelExporter.values())
		{
			for (Case testCase : CASES)
			{
				cases.add(new Object[] {exporter, testCase});
			}
		}
		return cases.toArray(new Object[cases.size()][]);
	}

	@Test(dataProvider = "cases")
	public void freezePane(ExcelExporter exporter, Case testCase) throws Exception
	{
		byte[] data = export(exporter, testCase);
		int[] pane = exporter.isXlsx() ? readXlsxPane(data) : readXlsPane(data);
		Assert.assertEquals(pane[0], testCase.frozenColumns, "frozen columns");
		Assert.assertEquals(pane[1], testCase.frozenRows, "frozen rows");
	}

	@DataProvider
	public Object[][] metadataExporters()
	{
		return new Object[][] {{ExcelExporter.XLS_METADATA}, {ExcelExporter.XLSX_METADATA}};
	}

	/**
	 * Tests that the column edge of an element without a column name is ignored; it used to fail the export.
	 */
	@Test(dataProvider = "metadataExporters")
	public void columnEdgeWithoutColumnName(ExcelExporter exporter) throws Exception
	{
		freezePane(exporter, WITHOUT_COLUMN_NAME);
	}

	private static JasperPrint createPrint(Case testCase)
	{
		JasperPrint print = new JasperPrint();
		print.setName("freeze");
		print.setPageWidth(COLUMN_NAMES.length * CELL_WIDTH);
		print.setPageHeight(3 * CELL_HEIGHT);
		JRBasePrintPage page = new JRBasePrintPage();
		for (int row = 0; row < 3; row++)
		{
			JRBasePrintFrame frame = null;
			if (row == testCase.framedRow)
			{
				frame = new JRBasePrintFrame(print.getDefaultStyleProvider());
				frame.setY(row * CELL_HEIGHT);
				frame.setWidth(COLUMN_NAMES.length * CELL_WIDTH);
				frame.setHeight(CELL_HEIGHT);
				setEdges(frame, testCase, row, FRAME);
				page.addElement(frame);
			}
			for (int column = 0; column < COLUMN_NAMES.length; column++)
			{
				JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
				text.setX(column * CELL_WIDTH);
				// elements of a frame are placed relative to it
				text.setY(frame == null ? row * CELL_HEIGHT : 0);
				text.setWidth(CELL_WIDTH);
				text.setHeight(CELL_HEIGHT);
				text.setText(COLUMN_NAMES[column] + "/" + row);
				text.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_COLUMN_NAME, COLUMN_NAMES[column]);
				setEdges(text, testCase, row, column);
				if (frame == null)
				{
					page.addElement(text);
				}
				else
				{
					frame.addElement(text);
				}
			}
			if (row == 1 && testCase.elementWithoutColumnName)
			{
				JRBasePrintText text = new JRBasePrintText(print.getDefaultStyleProvider());
				text.setX(COLUMN_NAMES.length * CELL_WIDTH);
				text.setY(row * CELL_HEIGHT);
				text.setWidth(CELL_WIDTH);
				text.setHeight(CELL_HEIGHT);
				text.setText("no column");
				text.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_FREEZE_COLUMN_EDGE, "Right");
				page.addElement(text);
				print.setPageWidth((COLUMN_NAMES.length + 1) * CELL_WIDTH);
			}
		}
		print.addPage(page);
		return print;
	}

	private static void setEdges(JRPrintElement element, Case testCase, int row, int column)
	{
		for (Edge edge : testCase.edges)
		{
			if (edge.row == row && edge.column == column)
			{
				element.getPropertiesMap().setProperty(edge.property, edge.value);
			}
		}
	}

	private static byte[] export(ExcelExporter exporterType, Case testCase) throws JRException
	{
		DefaultJasperReportsContext context = DefaultJasperReportsContext.getInstance();
		Exporter<ExporterInput, ?, ?, OutputStreamExporterOutput> exporter;
		AbstractXlsReportConfiguration configuration;
		switch (exporterType)
		{
			case XLS:
			{
				JRXlsExporter xlsExporter = new JRXlsExporter(context);
				SimpleXlsReportConfiguration xlsConfiguration = new SimpleXlsReportConfiguration();
				xlsExporter.setConfiguration(xlsConfiguration);
				exporter = xlsExporter;
				configuration = xlsConfiguration;
				break;
			}
			case XLSX:
			{
				JRXlsxExporter xlsxExporter = new JRXlsxExporter(context);
				SimpleXlsxReportConfiguration xlsxConfiguration = new SimpleXlsxReportConfiguration();
				xlsxExporter.setConfiguration(xlsxConfiguration);
				exporter = xlsxExporter;
				configuration = xlsxConfiguration;
				break;
			}
			case XLS_METADATA:
			{
				JRXlsMetadataExporter xlsExporter = new JRXlsMetadataExporter(context);
				SimpleXlsMetadataReportConfiguration xlsConfiguration = new SimpleXlsMetadataReportConfiguration();
				xlsConfiguration.setColumnNames(COLUMN_NAMES);
				xlsExporter.setConfiguration(xlsConfiguration);
				exporter = xlsExporter;
				configuration = xlsConfiguration;
				break;
			}
			case XLSX_METADATA:
			default:
			{
				XlsxMetadataExporter xlsxExporter = new XlsxMetadataExporter(context);
				SimpleXlsxMetadataReportConfiguration xlsxConfiguration = new SimpleXlsxMetadataReportConfiguration();
				xlsxConfiguration.setColumnNames(COLUMN_NAMES);
				xlsxExporter.setConfiguration(xlsxConfiguration);
				exporter = xlsxExporter;
				configuration = xlsxConfiguration;
				break;
			}
		}
		configuration.setFreezeColumn(testCase.freezeColumn);
		configuration.setFreezeRow(testCase.freezeRow);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		exporter.setExporterInput(new SimpleExporterInput(createPrint(testCase)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();
		return out.toByteArray();
	}

	/**
	 * Returns the frozen columns and rows of the first sheet, 0 and 0 when it has no freeze pane.
	 */
	private static int[] readXlsPane(byte[] data) throws IOException
	{
		try (HSSFWorkbook workbook = new HSSFWorkbook(new ByteArrayInputStream(data)))
		{
			PaneInformation pane = workbook.getSheetAt(0).getPaneInformation();
			if (pane == null || !pane.isFreezePane())
			{
				return new int[] {0, 0};
			}
			return new int[] {pane.getVerticalSplitPosition(), pane.getHorizontalSplitPosition()};
		}
	}

	/**
	 * Returns the frozen columns and rows of the first sheet, 0 and 0 when it has no freeze pane.
	 */
	private static int[] readXlsxPane(byte[] data) throws IOException
	{
		String sheet = new String(readEntry(data, "xl/worksheets/sheet1.xml"), StandardCharsets.UTF_8);
		Matcher matcher = XLSX_PANE.matcher(sheet);
		if (!matcher.find())
		{
			return new int[] {0, 0};
		}
		return new int[] {
			matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2)),
			matcher.group(4) == null ? 0 : Integer.parseInt(matcher.group(4))
			};
	}

	private static byte[] readEntry(byte[] zipData, String name) throws IOException
	{
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipData)))
		{
			for (ZipEntry entry; (entry = zip.getNextEntry()) != null;)
			{
				if (entry.getName().equals(name))
				{
					return readAll(zip);
				}
			}
		}
		throw new IllegalArgumentException("no " + name + " entry");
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
