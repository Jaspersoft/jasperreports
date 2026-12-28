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
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.JRRtfExporter;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleWriterExporterOutput;

/**
 * Checks the image grid exported to RTF, by reading each picture shape (shape type 75) Word draws:
 * <ul>
 * <li>its rectangle, \shpleft to \shpbottom, in twips from the page's top-left corner (\shpbxpage, \shpbypage);
 * the pages are separated by \page;</li>
 * <li>its Rotation, clockwise, in 1/65536 degrees; for quarter turns the rectangle is the turned shape's bounding box,
 * so the frame is the rectangle with its sides swapped about the same centre;</li>
 * <li>its crops, cropFromLeft and the others, in 1/65536 of the picture, negative where the picture is smaller than
 * the frame;</li>
 * <li>its picture, a PNG or JPEG in hex in the pib property.</li>
 * </ul>
 * Other markup, such as flips or other picture formats, fails the test.
 */
public class RtfImageGridTest
{
	private static final double TWIPS_PER_POINT = 20;
	// rotations and crops are 16.16 fixed point numbers
	private static final double FIXED_ONE = 65536;

	// shape edges are whole twips (0.05 pt), and the crops are 1/65536 of the picture, about 0.004 pt for 240 pt
	private static final double TOLERANCE = 0.06;

	private static final Pattern PAGE_BREAK = Pattern.compile("\\\\page(?![a-z])");
	private static final Pattern SHAPE_START = Pattern.compile("\\{\\\\shp(?![a-z])");
	private static final Pattern SHAPE_RECT = Pattern.compile("\\\\shp(left|right|top|bottom)(-?\\d+)");
	private static final Pattern PROPERTY = Pattern.compile("\\{\\\\sp\\{\\\\sn ([A-Za-z]+)\\}\\{\\\\sv ([^{}]*)\\}\\}");
	private static final Pattern PICTURE = Pattern.compile("\\{\\\\pict\\\\(pngblip|jpegblip)\\s*([0-9a-fA-F\\s]*)\\}");

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException
	{
		StringWriter out = new StringWriter();
		JRRtfExporter exporter = new JRRtfExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleWriterExporterOutput(out));
		exporter.exportReport();
		String rtf = out.toString();

		List<Integer> pageBreaks = new ArrayList<>();
		Matcher pageBreak = PAGE_BREAK.matcher(rtf);
		while (pageBreak.find())
		{
			pageBreaks.add(pageBreak.start());
		}

		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		Matcher shapeStart = SHAPE_START.matcher(rtf);
		int from = 0;
		while (shapeStart.find(from))
		{
			int end = groupEnd(rtf, shapeStart.start());
			String shape = rtf.substring(shapeStart.start(), end);
			from = end;
			int page = 0;
			while (page < pageBreaks.size() && pageBreaks.get(page) < shapeStart.start())
			{
				page++;
			}
			try
			{
				CroppedPicture picture = readPicture(page, shape);
				if (picture != null)
				{
					picture.addTo(observations, errors);
				}
			}
			catch (IllegalArgumentException e)
			{
				errors.add("page " + (page + 1) + ": " + e.getMessage());
			}
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors("RTF", configuration, errors);
	}

	/**
	 * The picture of a picture shape, or null for other shapes.
	 */
	private static CroppedPicture readPicture(int page, String shape)
	{
		Map<String, String> properties = new HashMap<>();
		Matcher property = PROPERTY.matcher(shape);
		while (property.find())
		{
			properties.put(property.group(1), property.group(2).trim());
		}
		if (!"75".equals(properties.get("shapeType")))
		{
			return null;
		}
		if (properties.containsKey("fFlipH") || properties.containsKey("fFlipV"))
		{
			throw new IllegalArgumentException("flipped picture");
		}

		Map<String, Double> rect = new HashMap<>();
		Matcher side = SHAPE_RECT.matcher(shape);
		while (side.find())
		{
			if (rect.put(side.group(1), Double.parseDouble(side.group(2)) / TWIPS_PER_POINT) != null)
			{
				throw new IllegalArgumentException("picture shape with two \\shp" + side.group(1));
			}
		}
		if (rect.size() != 4 || !shape.contains("\\shpbxpage") || !shape.contains("\\shpbypage"))
		{
			throw new IllegalArgumentException("picture shape not placed on the page");
		}

		Matcher picture = PICTURE.matcher(shape);
		if (!picture.find())
		{
			throw new IllegalArgumentException("picture shape without a PNG or JPEG picture");
		}

		double angle = fixed(properties, "Rotation");
		double left = rect.get("left");
		double top = rect.get("top");
		double width = rect.get("right") - left;
		double height = rect.get("bottom") - top;
		// a quarter turn's rectangle is the turned frame: its sides are swapped about the same centre
		boolean quarterTurn = Math.abs(Math.IEEEremainder(angle, 180)) == 90;
		double frameWidth = quarterTurn ? height : width;
		double frameHeight = quarterTurn ? width : height;
		Rectangle2D frame = new Rectangle2D.Double(left + (width - frameWidth) / 2, top + (height - frameHeight) / 2, frameWidth, frameHeight);

		return new CroppedPicture(page, frame, angle,
			fixed(properties, "cropFromLeft"), fixed(properties, "cropFromTop"),
			fixed(properties, "cropFromRight"), fixed(properties, "cropFromBottom"),
			hex(picture.group(2)));
	}

	/**
	 * A 16.16 fixed point property; an absent one is 0.
	 */
	private static double fixed(Map<String, String> properties, String name)
	{
		String value = properties.get(name);
		return value == null ? 0 : Long.parseLong(value) / FIXED_ONE;
	}

	/**
	 * Where the group that starts at the index ends, after its closing brace; escaped braces don't count.
	 */
	private static int groupEnd(String rtf, int start)
	{
		int depth = 0;
		for (int i = start; i < rtf.length(); i++)
		{
			char c = rtf.charAt(i);
			if (c == '\\')
			{
				i++;
			}
			else if (c == '{')
			{
				depth++;
			}
			else if (c == '}' && --depth == 0)
			{
				return i + 1;
			}
		}
		throw new IllegalArgumentException("unclosed group at " + start);
	}

	private static byte[] hex(String digits)
	{
		String hex = digits.replaceAll("\\s", "");
		byte[] bytes = new byte[hex.length() / 2];
		for (int i = 0; i < bytes.length; i++)
		{
			bytes[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
		}
		return bytes;
	}
}
