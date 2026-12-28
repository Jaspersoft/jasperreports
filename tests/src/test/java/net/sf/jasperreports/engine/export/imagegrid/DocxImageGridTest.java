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
import net.sf.jasperreports.engine.export.ooxml.JRDocxExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

/**
 * Checks the image grid exported to DOCX, one table per page, by reading each picture's frame from the table cell
 * holding it, as Word and LibreOffice lay it out:
 * <ul>
 * <li>Each image's cell is the element's box: its grid columns are the element's width, and its row the element's
 * height once the row's largest bottom cell margin is added, which Word adds to the row height the exporter writes.
 * The image cells of a table are the page's elements in order, row by row.</li>
 * <li>The picture is anchored horizontally to the column, which starts at the cell's left margin, and vertically to
 * the cell's paragraph. A row's paragraphs start the largest top margin plus top border of the row below the top of
 * the row, which Word and LibreOffice draw half the cell's own top border above the cell's edge.</li>
 * <li>The anchor's extent is the frame before it is turned about its centre (a:xfrm rot, in 1/60000 degrees,
 * clockwise); a:srcRect crops it, in 1/100000 of the picture; fillRect has no insets.</li>
 * </ul>
 * Other markup, such as inline pictures, other anchor origins, effect extents or flips, fails the test.
 */
public class DocxImageGridTest
{
	private static final String WORDML = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
	private static final String WORD_DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing";

	private static final double EMU_PER_POINT = 12700;
	private static final double TWIPS_PER_POINT = 20;
	// border widths are in eighths of a point
	private static final double BORDER_UNITS_PER_POINT = 8;

	// EMU are whole numbers, about 0.0001 pt, and the crops are rounded to 1/100000 of the picture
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
		JRDocxExporter exporter = new JRDocxExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		OfficePackage docx = new OfficePackage(out.toByteArray());
		String documentName = "word/document.xml";
		Map<String, String> relationships = docx.relationships(documentName);
		Element body = OfficePackage.requiredDescendant(docx.xml(documentName), WORDML, "body");
		List<Element> tables = OfficePackage.children(body, WORDML, "tbl");

		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		int pages = ImageGrid.Source.values().length;
		if (tables.size() != pages)
		{
			errors.add(tables.size() + " tables, expected one per page, " + pages);
		}
		for (int page = 0; page < Math.min(pages, tables.size()); page++)
		{
			readTable(docx, relationships, page, tables.get(page), observations, errors);
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors("DOCX", configuration, errors);
	}

	private static void readTable(OfficePackage docx, Map<String, String> relationships, int page, Element table,
		Map<Cell, Observation> observations, List<String> errors)
	{
		List<Cell> cells = new ArrayList<>();
		for (Cell cell : ImageGrid.getCells())
		{
			if (cell.getPage() == page)
			{
				cells.add(cell);
			}
		}

		List<Double> gridColumns = new ArrayList<>();
		for (Element gridColumn : OfficePackage.descendants(OfficePackage.requiredDescendant(table, WORDML, "tblGrid"), WORDML, "gridCol"))
		{
			gridColumns.add(OfficePackage.requiredNumber(gridColumn, "w:w") / TWIPS_PER_POINT);
		}

		int imageCells = 0;
		for (Element row : OfficePackage.children(table, WORDML, "tr"))
		{
			List<Element> rowCells = OfficePackage.children(row, WORDML, "tc");
			double maxTop = 0;
			double maxBottomMargin = 0;
			for (Element rowCell : rowCells)
			{
				maxTop = Math.max(maxTop, margin(rowCell, "top") + border(rowCell, "top"));
				maxBottomMargin = Math.max(maxBottomMargin, margin(rowCell, "bottom"));
			}
			Element trHeight = OfficePackage.requiredDescendant(row, WORDML, "trHeight");
			double rowHeight = OfficePackage.requiredNumber(trHeight, "w:val") / TWIPS_PER_POINT + maxBottomMargin;

			int column = 0;
			for (Element rowCell : rowCells)
			{
				double cellWidth = 0;
				Element gridSpan = OfficePackage.descendant(rowCell, WORDML, "gridSpan");
				int span = gridSpan == null ? 1 : (int) OfficePackage.requiredNumber(gridSpan, "w:val");
				for (int i = column; i < Math.min(column + span, gridColumns.size()); i++)
				{
					cellWidth += gridColumns.get(i);
				}
				column += span;

				List<Element> drawings = OfficePackage.descendants(rowCell, WORDML, "drawing");
				if (drawings.isEmpty())
				{
					continue;
				}
				if (imageCells >= cells.size())
				{
					errors.add("page " + (page + 1) + ": more image cells than elements");
					return;
				}
				Cell cell = cells.get(imageCells++);
				try
				{
					boolean merged = OfficePackage.descendant(rowCell, WORDML, "vMerge") != null;
					if (Math.abs(cellWidth - ImageGrid.BOX_WIDTH) > TOLERANCE || Math.abs(rowHeight - ImageGrid.BOX_HEIGHT) > TOLERANCE || merged)
					{
						throw new IllegalArgumentException("image cell " + cellWidth + " x " + rowHeight + " pt" + (merged ? ", merged vertically" : ""));
					}
					Element vAlign = OfficePackage.descendant(rowCell, WORDML, "vAlign");
					if (vAlign != null && !"top".equals(vAlign.getAttribute("w:val")))
					{
						throw new IllegalArgumentException("image cell aligned " + vAlign.getAttribute("w:val"));
					}
					// where the anchors' column and paragraph start, from the element's top-left corner
					double columnX = margin(rowCell, "left");
					double paragraphY = maxTop - border(rowCell, "top") / 2;
					for (Element drawing : drawings)
					{
						readPicture(docx, relationships, cell, columnX, paragraphY, drawing).addTo(observations, errors);
					}
				}
				catch (IllegalArgumentException e)
				{
					errors.add("page " + (page + 1) + " " + cell + ": " + e.getMessage());
				}
			}
		}
		if (imageCells != cells.size())
		{
			errors.add("page " + (page + 1) + ": " + imageCells + " image cells, expected " + cells.size());
		}
	}

	private static CroppedPicture readPicture(OfficePackage docx, Map<String, String> relationships, Cell cell,
		double columnX, double paragraphY, Element drawing)
	{
		Element anchor = OfficePackage.descendant(drawing, WORD_DRAWING, "anchor");
		if (anchor == null)
		{
			throw new IllegalArgumentException("picture not anchored");
		}
		Element positionH = OfficePackage.requiredDescendant(anchor, WORD_DRAWING, "positionH");
		Element positionV = OfficePackage.requiredDescendant(anchor, WORD_DRAWING, "positionV");
		if (!"column".equals(positionH.getAttribute("relativeFrom")) || !"paragraph".equals(positionV.getAttribute("relativeFrom")))
		{
			throw new IllegalArgumentException("picture anchored to " + positionH.getAttribute("relativeFrom") + " and " + positionV.getAttribute("relativeFrom"));
		}
		Element effectExtent = OfficePackage.descendant(anchor, WORD_DRAWING, "effectExtent");
		if (effectExtent != null && (OfficePackage.number(effectExtent, "l", 0) != 0 || OfficePackage.number(effectExtent, "t", 0) != 0
			|| OfficePackage.number(effectExtent, "r", 0) != 0 || OfficePackage.number(effectExtent, "b", 0) != 0))
		{
			throw new IllegalArgumentException("picture with an effect extent");
		}
		Element extent = OfficePackage.requiredDescendant(anchor, WORD_DRAWING, "extent");

		Element blip = OfficePackage.requiredDescendant(anchor, OfficePackage.DRAWINGML, "blip");
		String target = relationships.get(blip.getAttributeNS(OfficePackage.RELATIONSHIPS, "embed"));
		if (target == null)
		{
			throw new IllegalArgumentException("picture without image");
		}
		Element srcRect = OfficePackage.descendant(anchor, OfficePackage.DRAWINGML, "srcRect");
		Element fillRect = OfficePackage.requiredDescendant(anchor, OfficePackage.DRAWINGML, "fillRect");
		if (OfficePackage.crop(fillRect, "l") != 0 || OfficePackage.crop(fillRect, "t") != 0
			|| OfficePackage.crop(fillRect, "r") != 0 || OfficePackage.crop(fillRect, "b") != 0)
		{
			throw new IllegalArgumentException("picture with fillRect insets");
		}
		Element xfrm = OfficePackage.requiredDescendant(anchor, OfficePackage.DRAWINGML, "xfrm");
		if (xfrm.hasAttribute("flipH") || xfrm.hasAttribute("flipV"))
		{
			throw new IllegalArgumentException("flipped picture");
		}

		double x = columnX + position(positionH);
		double y = paragraphY + position(positionV);
		Rectangle2D frame = new Rectangle2D.Double(
			cell.getX() + x,
			cell.getY() + y,
			OfficePackage.requiredNumber(extent, "cx") / EMU_PER_POINT,
			OfficePackage.requiredNumber(extent, "cy") / EMU_PER_POINT
			);
		return new CroppedPicture(cell.getPage(), frame, OfficePackage.number(xfrm, "rot", 0) / 60000,
			OfficePackage.crop(srcRect, "l"), OfficePackage.crop(srcRect, "t"),
			OfficePackage.crop(srcRect, "r"), OfficePackage.crop(srcRect, "b"),
			docx.get(target));
	}

	private static double position(Element position)
	{
		Element offset = OfficePackage.descendant(position, WORD_DRAWING, "posOffset");
		if (offset == null)
		{
			throw new IllegalArgumentException("picture positioned by alignment");
		}
		return Double.parseDouble(offset.getTextContent().trim()) / EMU_PER_POINT;
	}

	/**
	 * A cell margin in points; the exporter writes all four.
	 */
	private static double margin(Element cell, String side)
	{
		Element margins = OfficePackage.descendant(cell, WORDML, "tcMar");
		Element margin = margins == null ? null : OfficePackage.descendant(margins, WORDML, side);
		return margin == null ? 0 : OfficePackage.requiredNumber(margin, "w:w") / TWIPS_PER_POINT;
	}

	/**
	 * A cell border's width in points, 0 when there is none.
	 */
	private static double border(Element cell, String side)
	{
		Element borders = OfficePackage.descendant(cell, WORDML, "tcBorders");
		Element border = borders == null ? null : OfficePackage.descendant(borders, WORDML, side);
		if (border == null || "nil".equals(border.getAttribute("w:val")) || "none".equals(border.getAttribute("w:val")))
		{
			return 0;
		}
		return OfficePackage.number(border, "w:sz", 0) / BORDER_UNITS_PER_POINT;
	}
}
