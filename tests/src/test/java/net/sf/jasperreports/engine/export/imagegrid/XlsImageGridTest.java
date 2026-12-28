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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.hssf.usermodel.HSSFClientAnchor;
import org.apache.poi.hssf.usermodel.HSSFPatriarch;
import org.apache.poi.hssf.usermodel.HSSFPicture;
import org.apache.poi.hssf.usermodel.HSSFRow;
import org.apache.poi.hssf.usermodel.HSSFShape;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.engine.export.imagegrid.XlsxImageGridTest.Locator;
import net.sf.jasperreports.engine.export.imagegrid.XlsxImageGridTest.Placement;
import net.sf.jasperreports.engine.export.imagegrid.XlsxImageGridTest.SheetLayout;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.export.SimpleXlsMetadataReportConfiguration;
import net.sf.jasperreports.poi.export.JRXlsExporter;
import net.sf.jasperreports.poi.export.JRXlsMetadataExporter;

/**
 * Checks the image grid exported to XLS by the grid exporter, read back with POI. The pages are one below the other on
 * one sheet, each with its margins. Each picture has a client anchor: its corners are cells and offsets in 1/1024 of
 * the column's width and 1/256 of the row's height. Column widths are in 1/256 characters, which the exporter writes
 * at 45 per point; row heights are in points. The anchor is the picture's box after it is turned about its centre by
 * its rotation, in degrees, clockwise, so the frame is the anchor with its sides swapped for quarter turns.
 * <p>
 * XLS pictures can't be cropped, so the exporter draws only the part of the image an element shows into the raster,
 * and the raster fills the frame. The symbol and the marker are measured in the raster, to the pixel.
 * <p>
 * Placements are within 0.75 pt, not exact. The exporter sizes and places the part it draws in whole report pixels,
 * which makes a 68.4 pt RETAIN_SHAPE height 68 pt. It also writes the anchor offsets as the fraction of the cell times
 * 1023 and 255, truncated, where the format reads 1/1024 and 1/256: the pictures come out up to 0.35 pt short of their
 * right and bottom edges, and 0.26 pt above the top one.
 * <p>
 * The metadata exporter writes a row of cells per row of elements, a column per column name, each cell sized to its
 * element, and places the picture in its cell the same way.
 */
public class XlsImageGridTest
{
	// the exporter writes column widths as 45 units per point
	private static final double COLUMN_UNITS_PER_POINT = 45;

	// whole report pixels for the part drawn, 0.4 pt here, and the anchor offsets, up to 0.35 pt (see above)
	private static final double TOLERANCE = 0.75;

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRXlsExporter exporter = new JRXlsExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		check("XLS", configuration, out.toByteArray(), (sheet, x, y) ->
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
		JRXlsMetadataExporter exporter = new JRXlsMetadataExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		SimpleXlsMetadataReportConfiguration reportConfiguration = new SimpleXlsMetadataReportConfiguration();
		reportConfiguration.setColumnNames(ImageGrid.COLUMN_NAMES);
		exporter.setConfiguration(reportConfiguration);
		exporter.exportReport();

		check("XLS metadata", configuration, out.toByteArray(), XlsxImageGridTest::metadataPlacement);
	}

	private static void check(String exporterName, Configuration configuration, byte[] xls, Locator locator) throws IOException
	{
		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		try (HSSFWorkbook workbook = new HSSFWorkbook(new ByteArrayInputStream(xls)))
		{
			if (workbook.getNumberOfSheets() != 1)
			{
				errors.add(workbook.getNumberOfSheets() + " sheets, expected the pages on one");
			}
			HSSFSheet sheet = workbook.getSheetAt(0);
			SheetLayout layout = layout(sheet);
			HSSFPatriarch patriarch = sheet.getDrawingPatriarch();
			for (HSSFShape shape : patriarch == null ? new ArrayList<HSSFShape>() : patriarch.getChildren())
			{
				try
				{
					if (!(shape instanceof HSSFPicture))
					{
						throw new IllegalArgumentException("shape " + shape.getClass().getSimpleName());
					}
					readPicture(layout, locator, (HSSFPicture) shape).addTo(observations, errors);
				}
				catch (IllegalArgumentException e)
				{
					errors.add(e.getMessage());
				}
			}
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors(exporterName, configuration, errors);
	}

	private static CroppedPicture readPicture(SheetLayout layout, Locator locator, HSSFPicture picture)
	{
		HSSFClientAnchor anchor = (HSSFClientAnchor) picture.getAnchor();
		double left = x(layout, anchor.getCol1(), anchor.getDx1());
		double top = y(layout, anchor.getRow1(), anchor.getDy1());
		double right = x(layout, anchor.getCol2(), anchor.getDx2());
		double bottom = y(layout, anchor.getRow2(), anchor.getDy2());

		double centerX = (left + right) / 2;
		double centerY = (top + bottom) / 2;
		Placement placement = locator.locate(layout, centerX, centerY);
		if (placement == null || placement.cell == null)
		{
			throw new IllegalArgumentException("picture outside every element, anchor at " + left + ", " + top);
		}
		Cell cell = placement.cell;

		// the anchor is the turned frame: a quarter turn swaps its sides about the same centre
		double angle = picture.getRotationDegree();
		boolean quarterTurn = Math.abs(Math.IEEEremainder(angle, 180)) == 90;
		double frameWidth = quarterTurn ? bottom - top : right - left;
		double frameHeight = quarterTurn ? right - left : bottom - top;
		Rectangle2D frame = new Rectangle2D.Double(
			cell.getX() + centerX - frameWidth / 2 - placement.x,
			cell.getY() + centerY - frameHeight / 2 - placement.y,
			frameWidth, frameHeight);
		return CroppedPicture.cutOut(cell.getPage(), frame, angle, picture.getPictureData().getData());
	}

	private static double x(SheetLayout layout, int column, int offset)
	{
		double start = layout.columnStart(column);
		return start + offset / 1024d * (layout.columnStart(column + 1) - start);
	}

	private static double y(SheetLayout layout, int row, int offset)
	{
		double start = layout.rowStart(row);
		return start + offset / 256d * (layout.rowStart(row + 1) - start);
	}

	/**
	 * The sheet's columns and rows, as far as its last row and a column past the last cell.
	 */
	static SheetLayout layout(HSSFSheet sheet)
	{
		List<Double> rowHeights = new ArrayList<>();
		int lastColumn = 0;
		for (int i = 0; i <= sheet.getLastRowNum() + 1; i++)
		{
			HSSFRow row = sheet.getRow(i);
			rowHeights.add((double) (row == null ? sheet.getDefaultRowHeightInPoints() : row.getHeightInPoints()));
			if (row != null)
			{
				lastColumn = Math.max(lastColumn, row.getLastCellNum());
			}
		}
		List<Double> columnWidths = new ArrayList<>();
		for (int i = 0; i <= lastColumn + 1; i++)
		{
			columnWidths.add(sheet.getColumnWidth(i) / COLUMN_UNITS_PER_POINT);
		}
		return new SheetLayout(columnWidths, rowHeights);
	}
}
