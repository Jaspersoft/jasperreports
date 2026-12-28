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
 * along with JasperReports. If not, see <http://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.engine.export.imagegrid;

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Element;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.engine.export.ooxml.JRXlsxExporter;
import net.sf.jasperreports.engine.export.ooxml.XlsxMetadataExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleXlsxMetadataReportConfiguration;

/**
 * Checks the image grid exported to XLSX by the grid exporter and by the metadata exporter, by reading each picture's
 * two-cell anchor from the drawing and laying it out on the sheet's columns and rows:
 * <ul>
 * <li>Column widths are in characters, which the exporters convert from points at 256 / 45 points per character; row
 * heights are in points.</li>
 * <li>The anchor's corners are cells and offsets from their top-left corners, in EMU. The anchor is the picture's box
 * after it is turned about its centre (a:xfrm rot, in 1/60000 degrees, clockwise), so the frame is the anchor with its
 * sides swapped for quarter turns. a:srcRect crops it, in 1/100000 of the picture; fillRect has no insets.</li>
 * <li>The grid exporter writes the pages one below the other on one sheet, each with its margins, so a point of the
 * sheet is on page y / page height. The metadata exporter writes one row of cells per row of elements, one column per
 * column name, page after page; each such cell must be the element's size.</li>
 * </ul>
 */
public class XlsxImageGridTest
{
	private static final String SPREADSHEETML = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
	private static final String SPREADSHEET_DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing";

	private static final double EMU_PER_POINT = 12700;
	// the exporters write a column width in characters as points * 45 / 256
	private static final double POINTS_PER_CHARACTER = 256d / 45;

	// EMU are whole numbers, about 0.0001 pt, the crops are rounded to 1/100000 of the picture,
	// and column widths are floats, about 0.00001 pt per column
	private static final double TOLERANCE = 0.01;

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRXlsxExporter exporter = new JRXlsxExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		check("XLSX", configuration, out.toByteArray(), (sheet, x, y) ->
		{
			int page = (int) Math.floor(y / ImageGrid.PAGE_HEIGHT);
			double pageY = page * ImageGrid.PAGE_HEIGHT;
			Cell cell = ImageGrid.findCell(page, x, y - pageY);
			return cell == null ? null : new Placement(cell, cell.getX(), pageY + cell.getY());
		});
	}

	@Test(dataProvider = "configurations")
	public void imageGridMetadata(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		XlsxMetadataExporter exporter = new XlsxMetadataExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		SimpleXlsxMetadataReportConfiguration reportConfiguration = new SimpleXlsxMetadataReportConfiguration();
		reportConfiguration.setColumnNames(ImageGrid.COLUMN_NAMES);
		exporter.setConfiguration(reportConfiguration);
		exporter.exportReport();

		check("XLSX metadata", configuration, out.toByteArray(), XlsxImageGridTest::metadataPlacement);
	}

	/**
	 * The element whose metadata cell holds the point: a row of cells per row of elements, page after page,
	 * a column per column name.
	 */
	static Placement metadataPlacement(SheetLayout sheet, double x, double y)
	{
		int column = sheet.columnAt(x);
		int row = sheet.rowAt(y);
		if (column < 0 || column >= ImageGrid.COLUMNS || row < 0 || row >= ImageGrid.Source.values().length * ImageGrid.ROWS)
		{
			return null;
		}
		double width = sheet.columnStart(column + 1) - sheet.columnStart(column);
		double height = sheet.rowStart(row + 1) - sheet.rowStart(row);
		if (Math.abs(width - ImageGrid.BOX_WIDTH) > TOLERANCE || Math.abs(height - ImageGrid.BOX_HEIGHT) > TOLERANCE)
		{
			throw new IllegalArgumentException("picture in a " + width + " x " + height + " pt cell");
		}
		int page = row / ImageGrid.ROWS;
		Cell cell = null;
		for (Cell candidate : ImageGrid.getCells())
		{
			if (candidate.getPage() == page && candidate.getRow() == row % ImageGrid.ROWS && candidate.getColumn() == column)
			{
				cell = candidate;
			}
		}
		return new Placement(cell, sheet.columnStart(column), sheet.rowStart(row));
	}

	private static void check(String exporterName, Configuration configuration, byte[] xlsx, Locator locator) throws IOException
	{
		OfficePackage xlsxPackage = new OfficePackage(xlsx);
		String sheetName = "xl/worksheets/sheet1.xml";
		Element sheet = xlsxPackage.xml(sheetName);
		SheetLayout layout = new SheetLayout(sheet);
		Element drawing = OfficePackage.requiredDescendant(sheet, SPREADSHEETML, "drawing");
		String drawingName = xlsxPackage.relationships(sheetName).get(drawing.getAttributeNS(OfficePackage.RELATIONSHIPS, "id"));
		Map<String, String> relationships = xlsxPackage.relationships(drawingName);

		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		for (Element anchor : OfficePackage.children(xlsxPackage.xml(drawingName), SPREADSHEET_DRAWING, "twoCellAnchor"))
		{
			try
			{
				readPicture(xlsxPackage, relationships, layout, locator, anchor).addTo(observations, errors);
			}
			catch (IllegalArgumentException e)
			{
				errors.add(e.getMessage());
			}
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors(exporterName, configuration, errors);
	}

	private static CroppedPicture readPicture(OfficePackage xlsx, Map<String, String> relationships, SheetLayout layout,
		Locator locator, Element anchor)
	{
		Element from = OfficePackage.requiredDescendant(anchor, SPREADSHEET_DRAWING, "from");
		Element to = OfficePackage.requiredDescendant(anchor, SPREADSHEET_DRAWING, "to");
		double left = layout.columnStart(index(from, "col")) + offset(from, "colOff");
		double top = layout.rowStart(index(from, "row")) + offset(from, "rowOff");
		double right = layout.columnStart(index(to, "col")) + offset(to, "colOff");
		double bottom = layout.rowStart(index(to, "row")) + offset(to, "rowOff");

		Placement placement = locator.locate(layout, (left + right) / 2, (top + bottom) / 2);
		if (placement == null || placement.cell == null)
		{
			throw new IllegalArgumentException("picture outside every element, anchor at " + left + ", " + top);
		}

		Element picture = OfficePackage.requiredDescendant(anchor, SPREADSHEET_DRAWING, "pic");
		Element blip = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "blip");
		String target = relationships.get(blip.getAttributeNS(OfficePackage.RELATIONSHIPS, "embed"));
		if (target == null)
		{
			throw new IllegalArgumentException("picture without image");
		}
		Element srcRect = OfficePackage.descendant(picture, OfficePackage.DRAWINGML, "srcRect");
		Element fillRect = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "fillRect");
		if (fillRect.hasAttributes())
		{
			throw new IllegalArgumentException("picture with fillRect insets");
		}
		Element xfrm = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "xfrm");
		if (xfrm.hasAttribute("flipH") || xfrm.hasAttribute("flipV"))
		{
			throw new IllegalArgumentException("flipped picture");
		}
		double angle = OfficePackage.number(xfrm, "rot", 0) / 60000;

		// the anchor is the turned frame: a quarter turn swaps its sides about the same centre
		double width = right - left;
		double height = bottom - top;
		boolean quarterTurn = Math.abs(Math.IEEEremainder(angle, 180)) == 90;
		double frameWidth = quarterTurn ? height : width;
		double frameHeight = quarterTurn ? width : height;
		Cell cell = placement.cell;
		Rectangle2D frame = new Rectangle2D.Double(
			cell.getX() + (left + right - frameWidth) / 2 - placement.x,
			cell.getY() + (top + bottom - frameHeight) / 2 - placement.y,
			frameWidth, frameHeight);
		return new CroppedPicture(cell.getPage(), frame, angle,
			OfficePackage.crop(srcRect, "l"), OfficePackage.crop(srcRect, "t"),
			OfficePackage.crop(srcRect, "r"), OfficePackage.crop(srcRect, "b"),
			xlsx.get(target));
	}

	private static int index(Element corner, String name)
	{
		return Integer.parseInt(OfficePackage.requiredDescendant(corner, SPREADSHEET_DRAWING, name).getTextContent().trim());
	}

	private static double offset(Element corner, String name)
	{
		return Double.parseDouble(OfficePackage.requiredDescendant(corner, SPREADSHEET_DRAWING, name).getTextContent().trim()) / EMU_PER_POINT;
	}

	/**
	 * An element and where its top-left corner is on the sheet, in points.
	 */
	static final class Placement
	{
		final Cell cell;
		final double x;
		final double y;

		Placement(Cell cell, double x, double y)
		{
			this.cell = cell;
			this.x = x;
			this.y = y;
		}
	}

	/**
	 * Finds the element a point of the sheet belongs to.
	 */
	interface Locator
	{
		Placement locate(SheetLayout sheet, double x, double y);
	}

	/**
	 * Where the sheet's columns and rows start, in points.
	 */
	static final class SheetLayout
	{
		private final List<Double> columnStarts = new ArrayList<>();
		private final List<Double> rowStarts = new ArrayList<>();

		/**
		 * From column widths and row heights in points.
		 */
		SheetLayout(List<Double> columnWidths, List<Double> rowHeights)
		{
			columnStarts.add(0d);
			for (double width : columnWidths)
			{
				columnStarts.add(columnStarts.get(columnStarts.size() - 1) + width);
			}
			rowStarts.add(0d);
			for (double height : rowHeights)
			{
				rowStarts.add(rowStarts.get(rowStarts.size() - 1) + height);
			}
		}

		/**
		 * From an XLSX sheet.
		 */
		SheetLayout(Element sheet)
		{
			columnStarts.add(0d);
			for (Element column : OfficePackage.descendants(sheet, SPREADSHEETML, "col"))
			{
				int min = (int) OfficePackage.requiredNumber(column, "min");
				int max = (int) OfficePackage.requiredNumber(column, "max");
				if (min != columnStarts.size())
				{
					throw new IllegalArgumentException("column " + min + " without a width before it");
				}
				for (int i = min; i <= max; i++)
				{
					columnStarts.add(columnStarts.get(columnStarts.size() - 1) + OfficePackage.requiredNumber(column, "width") * POINTS_PER_CHARACTER);
				}
			}

			Element format = OfficePackage.requiredDescendant(sheet, SPREADSHEETML, "sheetFormatPr");
			double defaultHeight = OfficePackage.requiredNumber(format, "defaultRowHeight");
			rowStarts.add(0d);
			for (Element row : OfficePackage.descendants(sheet, SPREADSHEETML, "row"))
			{
				int index = (int) OfficePackage.requiredNumber(row, "r");
				while (rowStarts.size() < index)
				{
					rowStarts.add(rowStarts.get(rowStarts.size() - 1) + defaultHeight);
				}
				rowStarts.add(rowStarts.get(rowStarts.size() - 1) + OfficePackage.number(row, "ht", defaultHeight));
			}
		}

		double columnStart(int column)
		{
			if (column >= columnStarts.size())
			{
				throw new IllegalArgumentException("picture anchored to column " + column + ", which has no width");
			}
			return columnStarts.get(column);
		}

		double rowStart(int row)
		{
			if (row >= rowStarts.size())
			{
				throw new IllegalArgumentException("picture anchored to row " + row + ", past the last row");
			}
			return rowStarts.get(row);
		}

		int columnAt(double x)
		{
			return indexAt(columnStarts, x);
		}

		int rowAt(double y)
		{
			return indexAt(rowStarts, y);
		}

		private static int indexAt(List<Double> starts, double position)
		{
			for (int i = 0; i < starts.size() - 1; i++)
			{
				if (position >= starts.get(i) && position < starts.get(i + 1))
				{
					return i;
				}
			}
			return -1;
		}
	}
}
