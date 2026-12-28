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

import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataFormatImpl;
import javax.imageio.stream.ImageInputStream;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.engine.export.oasis.JROdsExporter;
import net.sf.jasperreports.engine.export.oasis.JROdtExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

/**
 * Checks the image grid exported to ODT and ODS, by reading each picture's frame from the table cell holding it, as
 * LibreOffice shows it:
 * <ul>
 * <li>Each image's cell is the element's box: its columns are the element's width and its row the element's height.
 * The image cells are the elements in order, row by row, page after page: ODT writes a table per page, ODS one table.
 * Lengths are written in inches with 4 decimals, so the frames are placed in their cell rather than on the page,
 * where the rounding of a hundred rows adds up.</li>
 * <li>ODT puts a frame the size of the available area in the cell's paragraph, at the cell's padding, and the picture's
 * frame in it at svg:x and svg:y, turned about its centre by its draw:transform rotate, in radians, counterclockwise.
 * </li>
 * <li>ODS anchors the picture's frame to the cell, and places it with its draw:transform: turned about its top-left
 * corner, then moved by translate, from the cell's top-left corner.</li>
 * <li>The frame's graphic style cuts the picture with fo:clip, rect(top, right, bottom, left), lengths measured against
 * the picture's own size, negative where the picture is smaller than the frame; what is left fills the frame. The
 * picture's own size is its pixels at the resolution its data states, or at 96 pixels per inch when it states none.
 * The stated resolution is read with ImageIO's standard metadata, as LibreOffice reads PNG pHYs and JPEG JFIF densities.
 * </li>
 * </ul>
 * Other markup, such as other transforms or mirrored pictures, fails the test.
 */
public class OdfImageGridTest
{
	private static final String TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0";
	private static final String DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0";
	private static final String STYLE = "urn:oasis:names:tc:opendocument:xmlns:style:1.0";
	private static final String FO = "urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0";
	private static final String SVG = "urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0";
	private static final String XLINK = "http://www.w3.org/1999/xlink";

	// the resolution viewers size a raster at when it states none
	private static final double DEFAULT_IMAGE_DPI = 96;

	// lengths are written in inches with 4 decimals, about 0.004 pt, which the crops magnify up to 0.02 pt here
	private static final double TOLERANCE = 0.03;

	private static final Pattern LENGTH = Pattern.compile("(-?[0-9.]+)(in|cm|mm|pt)");
	private static final Pattern TRANSFORM = Pattern.compile("\\s*(rotate|translate)\\s*\\(([^)]*)\\)");

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void odt(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JROdtExporter exporter = new JROdtExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();
		check("ODT", configuration, out.toByteArray(), true);
	}

	@Test(dataProvider = "configurations")
	public void ods(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JROdsExporter exporter = new JROdsExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();
		check("ODS", configuration, out.toByteArray(), false);
	}

	private static void check(String exporterName, Configuration configuration, byte[] document, boolean text) throws IOException
	{
		OfficePackage odf = new OfficePackage(document);
		Element content = odf.xml("content.xml");
		Map<String, Element> styles = new HashMap<>();
		for (Element style : OfficePackage.descendants(content, STYLE, "style"))
		{
			styles.put(style.getAttributeNS(STYLE, "name"), style);
		}

		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		Iterator<Cell> cells = ImageGrid.getCells().iterator();
		for (Element table : OfficePackage.descendants(content, TABLE, "table"))
		{
			List<Double> columnWidths = new ArrayList<>();
			for (Element column : OfficePackage.descendants(table, TABLE, "table-column"))
			{
				double width = length(property(styles, column.getAttributeNS(TABLE, "style-name"), "table-column-properties", STYLE, "column-width"));
				for (int i = 0; i < repeated(column, "number-columns-repeated"); i++)
				{
					columnWidths.add(width);
				}
			}
			for (Element row : OfficePackage.children(table, TABLE, "table-row"))
			{
				if (repeated(row, "number-rows-repeated") != 1)
				{
					errors.add("repeated table rows");
					continue;
				}
				double rowHeight = length(property(styles, row.getAttributeNS(TABLE, "style-name"), "table-row-properties", STYLE, "row-height"));
				int column = 0;
				for (Element tableCell : OfficePackage.children(row, TABLE, "table-cell"))
				{
					int span = repeated(tableCell, "number-columns-spanned");
					int firstColumn = column;
					column += span * repeated(tableCell, "number-columns-repeated");
					List<Element> frames = OfficePackage.children(text ? firstParagraph(tableCell) : tableCell, DRAW, "frame");
					if (frames.isEmpty())
					{
						continue;
					}
					if (!cells.hasNext())
					{
						errors.add("more image cells than elements");
						continue;
					}
					Cell cell = cells.next();
					try
					{
						double cellWidth = 0;
						for (int i = firstColumn; i < firstColumn + span; i++)
						{
							cellWidth += columnWidths.get(i);
						}
						if (Math.abs(cellWidth - ImageGrid.BOX_WIDTH) > TOLERANCE || Math.abs(rowHeight - ImageGrid.BOX_HEIGHT) > TOLERANCE
							|| repeated(tableCell, "number-rows-spanned") != 1)
						{
							throw new IllegalArgumentException("image cell " + cellWidth + " x " + rowHeight + " pt, "
								+ repeated(tableCell, "number-rows-spanned") + " rows");
						}
						for (Element frame : frames)
						{
							CroppedPicture picture = text
								? readOdtPicture(odf, styles, cell, tableCell, frame)
								: readOdsPicture(odf, styles, cell, frame);
							picture.addTo(observations, errors);
						}
					}
					catch (IllegalArgumentException e)
					{
						errors.add("page " + (cell.getPage() + 1) + " " + cell + ": " + e.getMessage());
					}
				}
			}
		}
		if (cells.hasNext())
		{
			errors.add("fewer image cells than elements");
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors(exporterName, configuration, errors);
	}

	/**
	 * ODT: the frame in the cell's paragraph, at the cell's padding, holds the picture's frame, which turns about its centre.
	 */
	private static CroppedPicture readOdtPicture(OfficePackage odf, Map<String, Element> styles, Cell cell, Element tableCell, Element outerFrame)
	{
		if (!"as-char".equals(outerFrame.getAttributeNS("urn:oasis:names:tc:opendocument:xmlns:text:1.0", "anchor-type")))
		{
			throw new IllegalArgumentException("image frame anchored " + outerFrame.getAttributeNS("urn:oasis:names:tc:opendocument:xmlns:text:1.0", "anchor-type"));
		}
		String cellStyle = tableCell.getAttributeNS(TABLE, "style-name");
		double paddingLeft = length(property(styles, cellStyle, "table-cell-properties", FO, "padding-left"));
		double paddingTop = length(property(styles, cellStyle, "table-cell-properties", FO, "padding-top"));

		Element textBox = OfficePackage.requiredDescendant(outerFrame, DRAW, "text-box");
		List<Element> frames = OfficePackage.children(textBox, DRAW, "frame");
		if (frames.size() != 1)
		{
			throw new IllegalArgumentException(frames.size() + " frames in the image frame");
		}
		Element frame = frames.get(0);
		double angle = 0;
		Matcher transform = TRANSFORM.matcher(frame.getAttributeNS(DRAW, "transform"));
		int end = 0;
		while (transform.find() && transform.start() == end)
		{
			if (!"rotate".equals(transform.group(1)))
			{
				throw new IllegalArgumentException("picture frame transform " + frame.getAttributeNS(DRAW, "transform"));
			}
			angle -= Math.toDegrees(Double.parseDouble(transform.group(2).trim()));
			end = transform.end();
		}
		checkTransformRead(frame, end);

		Rectangle2D bounds = new Rectangle2D.Double(
			cell.getX() + paddingLeft + length(frame.getAttributeNS(SVG, "x")),
			cell.getY() + paddingTop + length(frame.getAttributeNS(SVG, "y")),
			length(frame.getAttributeNS(SVG, "width")),
			length(frame.getAttributeNS(SVG, "height")));
		return picture(odf, styles, cell, frame, bounds, angle);
	}

	/**
	 * ODS: the picture's frame, anchored to the cell, is turned about its top-left corner and moved by its transform.
	 */
	private static CroppedPicture readOdsPicture(OfficePackage odf, Map<String, Element> styles, Cell cell, Element frame)
	{
		double width = length(frame.getAttributeNS(SVG, "width"));
		double height = length(frame.getAttributeNS(SVG, "height"));
		AffineTransform placement = new AffineTransform();
		double angle = 0;
		Matcher transform = TRANSFORM.matcher(frame.getAttributeNS(DRAW, "transform"));
		int end = 0;
		while (transform.find() && transform.start() == end)
		{
			// each transformation applies to the result of the ones before it
			AffineTransform step = new AffineTransform();
			if ("rotate".equals(transform.group(1)))
			{
				double degrees = -Math.toDegrees(Double.parseDouble(transform.group(2).trim()));
				step.rotate(Math.toRadians(degrees));
				angle += degrees;
			}
			else
			{
				String[] values = transform.group(2).trim().split("[\\s,]+");
				step.translate(length(values[0]), values.length > 1 ? length(values[1]) : 0);
			}
			placement.preConcatenate(step);
			end = transform.end();
		}
		checkTransformRead(frame, end);

		Point2D center = placement.transform(new Point2D.Double(
			length(frame.getAttributeNS(SVG, "x")) + width / 2, length(frame.getAttributeNS(SVG, "y")) + height / 2), null);
		Rectangle2D bounds = new Rectangle2D.Double(
			cell.getX() + center.getX() - width / 2, cell.getY() + center.getY() - height / 2, width, height);
		return picture(odf, styles, cell, frame, bounds, angle);
	}

	private static void checkTransformRead(Element frame, int end)
	{
		if (!frame.getAttributeNS(DRAW, "transform").substring(end).trim().isEmpty())
		{
			throw new IllegalArgumentException("picture frame transform " + frame.getAttributeNS(DRAW, "transform"));
		}
	}

	private static CroppedPicture picture(OfficePackage odf, Map<String, Element> styles, Cell cell, Element frame, Rectangle2D bounds, double angle)
	{
		List<Element> images = OfficePackage.children(frame, DRAW, "image");
		if (images.size() != 1)
		{
			throw new IllegalArgumentException(images.size() + " images in the picture frame");
		}
		byte[] data = odf.get(images.get(0).getAttributeNS(XLINK, "href"));

		String styleName = frame.getAttributeNS(DRAW, "style-name");
		String mirror = property(styles, styleName, "graphic-properties", STYLE, "mirror");
		if (mirror != null && !"none".equals(mirror))
		{
			throw new IllegalArgumentException("mirrored picture");
		}
		double[] clip = {0, 0, 0, 0};
		String clipValue = property(styles, styleName, "graphic-properties", FO, "clip");
		if (clipValue != null)
		{
			if (!clipValue.startsWith("rect(") || !clipValue.endsWith(")"))
			{
				throw new IllegalArgumentException("picture clip " + clipValue);
			}
			String[] sides = clipValue.substring(5, clipValue.length() - 1).split("\\s*,\\s*|\\s+");
			if (sides.length != 4)
			{
				throw new IllegalArgumentException("picture clip " + clipValue);
			}
			for (int i = 0; i < 4; i++)
			{
				clip[i] = length(sides[i]);
			}
		}

		// the clip is measured against the picture's own size
		double[] size = ownSize(data);
		return new CroppedPicture(cell.getPage(), bounds, angle,
			clip[3] / size[0], clip[0] / size[1], clip[1] / size[0], clip[2] / size[1], data);
	}

	/**
	 * A raster's size in points as viewers show it: its pixels at the resolution its data states, or at 96 dpi.
	 */
	static double[] ownSize(byte[] data)
	{
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data)))
		{
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext())
			{
				throw new IllegalArgumentException("picture in an unknown format");
			}
			ImageReader reader = readers.next();
			try
			{
				reader.setInput(input);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				IIOMetadata metadata = reader.getImageMetadata(0);
				Element tree = metadata == null || !metadata.isStandardMetadataFormatSupported() ? null
					: (Element) metadata.getAsTree(IIOMetadataFormatImpl.standardMetadataFormatName);
				return new double[] {
					width * 72 / dpi(tree, "HorizontalPixelSize"),
					height * 72 / dpi(tree, "VerticalPixelSize")
				};
			}
			finally
			{
				reader.dispose();
			}
		}
		catch (IOException e)
		{
			throw new IllegalArgumentException("unreadable picture: " + e);
		}
	}

	/**
	 * The resolution standard metadata states, from its millimetres per pixel, or the default.
	 */
	private static double dpi(Element tree, String name)
	{
		NodeList nodes = tree == null ? null : tree.getElementsByTagName(name);
		if (nodes == null || nodes.getLength() == 0)
		{
			return DEFAULT_IMAGE_DPI;
		}
		double millimetresPerPixel = Double.parseDouble(((Element) nodes.item(0)).getAttribute("value"));
		return millimetresPerPixel > 0 ? 25.4 / millimetresPerPixel : DEFAULT_IMAGE_DPI;
	}

	/**
	 * The first paragraph of an ODT cell, which holds its frames.
	 */
	private static Element firstParagraph(Element tableCell)
	{
		List<Element> paragraphs = OfficePackage.children(tableCell, "urn:oasis:names:tc:opendocument:xmlns:text:1.0", "p");
		return paragraphs.isEmpty() ? tableCell : paragraphs.get(0);
	}

	/**
	 * A property of a style's properties element, or null.
	 */
	private static String property(Map<String, Element> styles, String styleName, String propertiesName, String namespace, String name)
	{
		Element style = styles.get(styleName);
		if (style == null)
		{
			throw new IllegalArgumentException("no style " + styleName);
		}
		Element properties = OfficePackage.descendant(style, STYLE, propertiesName);
		return properties == null || !properties.hasAttributeNS(namespace, name) ? null : properties.getAttributeNS(namespace, name);
	}

	private static int repeated(Element element, String name)
	{
		String value = element.getAttributeNS(TABLE, name);
		return value.isEmpty() ? 1 : Integer.parseInt(value);
	}

	/**
	 * A length in points.
	 */
	static double length(String value)
	{
		if (value == null)
		{
			throw new IllegalArgumentException("missing length");
		}
		Matcher matcher = LENGTH.matcher(value.trim());
		if (!matcher.matches())
		{
			throw new IllegalArgumentException("length " + value);
		}
		double number = Double.parseDouble(matcher.group(1));
		switch (matcher.group(2))
		{
			case "in":
				return number * 72;
			case "cm":
				return number * 72 / 2.54;
			case "mm":
				return number * 72 / 25.4;
			default:
				return number;
		}
	}
}
