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

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.type.HorizontalImageAlignEnum;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.engine.type.VerticalImageAlignEnum;
import net.sf.jasperreports.engine.util.ImageUtil;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleWriterExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;

/**
 * Tests that CLIP and RETAIN_SHAPE images exported to RTF get the fractional size and position
 * their natural size and alignment call for, rather than whole points.
 * <p>
 * The geometry is read back from the RTF: the shape rectangle (in twips, page coordinates)
 * and the crops (fractions of the picture, in 1/65536 units). For 90 and 270 degree rotations
 * the shape rectangle is the rotated picture's bounding box, so in the picture's own frame
 * its width and height are swapped.
 * <p>
 * Every image is 120 x 80 with 4 padding, so 112 x 72 is available to it. The natural size is the fractional
 * 50.6 x 30.3, so that rounding shows, or 150.6 x 90.3 for a CLIP image larger than its box, which is cropped.
 */
public class RtfImageGeometryTest
{
	private static final double NATURAL_WIDTH = 50.6;
	private static final double NATURAL_HEIGHT = 30.3;
	private static final double LARGE_NATURAL_WIDTH = 150.6;
	private static final double LARGE_NATURAL_HEIGHT = 90.3;

	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;
	private static final int AVAILABLE_WIDTH = BOX_WIDTH - 2 * PADDING;
	private static final int AVAILABLE_HEIGHT = BOX_HEIGHT - 2 * PADDING;
	private static final int GAP = 10;

	// crops are written in 1/65536 of the picture: about 0.001 pt here
	private static final double CROP_TOLERANCE = 0.01;
	// each shape edge is truncated to whole twips (0.05 pt)
	private static final double SHAPE_TOLERANCE = 0.06;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	// picture frames only (shape type 75), not the shapes drawn for the element's box
	private static final Pattern SHAPE = Pattern.compile(
		"\\\\shpleft(-?\\d+)\\\\shpright(-?\\d+)\\\\shptop(-?\\d+)\\\\shpbottom(-?\\d+)"
		+ "\\{\\\\sp\\{\\\\sn shapeType\\}\\{\\\\sv 75\\}\\}"
		+ ".*?\\{\\\\sn cropFromTop\\}\\{\\\\sv (-?\\d+)\\}\\}"
		+ "\\{\\\\sp\\{\\\\sn cropFromLeft\\}\\{\\\\sv (-?\\d+)\\}\\}"
		+ "\\{\\\\sp\\{\\\\sn cropFromBottom\\}\\{\\\\sv (-?\\d+)\\}\\}"
		+ "\\{\\\\sp\\{\\\\sn cropFromRight\\}\\{\\\\sv (-?\\d+)\\}\\}",
		Pattern.DOTALL
		);

	/**
	 * Black rectangle; only its natural size matters here.
	 */
	private static class FractionalSizeRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		private final double width;
		private final double height;

		FractionalSizeRenderer(double width, double height)
		{
			this.width = width;
			this.height = height;
		}

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return new SimpleDimension2D(width, height);
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
		}
	}

	/**
	 * One exported picture: its shape rectangle in points, relative to the element's padded area,
	 * and its crops as fractions of the picture.
	 */
	private static class Shape
	{
		double left, top, width, height;
		double cropTop, cropLeft, cropBottom, cropRight;
	}

	/**
	 * The report DPIs the tests run at. At 144 every length in report pixels is doubled, so the page is physically
	 * the same and so must be the shapes: a natural size is in points, whatever the report DPI.
	 */
	@DataProvider
	public Object[][] reportDpis()
	{
		return new Object[][] {{72}, {144}};
	}

	/**
	 * The picture fits in its box: the shape is the picture at its natural size, at the offset its alignment
	 * gives in its own frame, turned onto the padded area, with no crops.
	 */
	@Test(dataProvider = "reportDpis")
	public void clip(int reportDpi) throws JRException
	{
		checkClip(NATURAL_WIDTH, NATURAL_HEIGHT, reportDpi);
	}

	/**
	 * The picture is larger than its box: the shape is the part of it its alignment puts in its own frame,
	 * turned onto the padded area, and the rest is cropped, with positive crops.
	 */
	@Test(dataProvider = "reportDpis")
	public void clipLarge(int reportDpi) throws JRException
	{
		checkClip(LARGE_NATURAL_WIDTH, LARGE_NATURAL_HEIGHT, reportDpi);
	}

	private void checkClip(double naturalWidth, double naturalHeight, int reportDpi) throws JRException
	{
		List<Shape> shapes = export(ScaleImageEnum.CLIP, naturalWidth, naturalHeight, reportDpi);
		List<String> errors = new ArrayList<>();
		for (int i = 0; i < shapes.size(); i++)
		{
			Shape shape = shapes.get(i);
			RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
			HorizontalImageAlignEnum hAlign = H_ALIGNS[i % (H_ALIGNS.length * V_ALIGNS.length) / V_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[i % V_ALIGNS.length];
			String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
			double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;

			// the picture in its own frame, and the part of it inside the frame
			double pictureX = ImageUtil.getXAlignFactor(hAlign) * (frameWidth - naturalWidth);
			double pictureY = ImageUtil.getYAlignFactor(vAlign) * (frameHeight - naturalHeight);
			double visibleX = Math.max(0, pictureX);
			double visibleY = Math.max(0, pictureY);
			double visibleWidth = Math.min(frameWidth, pictureX + naturalWidth) - visibleX;
			double visibleHeight = Math.min(frameHeight, pictureY + naturalHeight) - visibleY;

			check(errors, label + " crop left", shape.cropLeft, (visibleX - pictureX) / naturalWidth, CROP_TOLERANCE);
			check(errors, label + " crop top", shape.cropTop, (visibleY - pictureY) / naturalHeight, CROP_TOLERANCE);
			check(errors, label + " crop right", shape.cropRight, (pictureX + naturalWidth - visibleX - visibleWidth) / naturalWidth, CROP_TOLERANCE);
			check(errors, label + " crop bottom", shape.cropBottom, (pictureY + naturalHeight - visibleY - visibleHeight) / naturalHeight, CROP_TOLERANCE);

			// where the visible part lands on the padded area, from two opposite corners
			double[] corner1 = toPaddedArea(rotation, visibleX, visibleY);
			double[] corner2 = toPaddedArea(rotation, visibleX + visibleWidth, visibleY + visibleHeight);
			double left = Math.min(corner1[0], corner2[0]);
			double top = Math.min(corner1[1], corner2[1]);
			check(errors, label + " shape left", shape.left, left, SHAPE_TOLERANCE);
			check(errors, label + " shape top", shape.top, top, SHAPE_TOLERANCE);
			check(errors, label + " shape width", shape.width, Math.max(corner1[0], corner2[0]) - left, SHAPE_TOLERANCE);
			check(errors, label + " shape height", shape.height, Math.max(corner1[1], corner2[1]) - top, SHAPE_TOLERANCE);
		}
		assertNoErrors(errors);
	}

	/**
	 * Maps a point of the image's own frame to the padded area it is turned onto.
	 */
	private static double[] toPaddedArea(RotationEnum rotation, double x, double y)
	{
		switch (rotation)
		{
			case LEFT:
				return new double[]{y, AVAILABLE_HEIGHT - x};
			case RIGHT:
				return new double[]{AVAILABLE_WIDTH - y, x};
			case UPSIDE_DOWN:
				return new double[]{AVAILABLE_WIDTH - x, AVAILABLE_HEIGHT - y};
			case NONE:
			default:
				return new double[]{x, y};
		}
	}

	/**
	 * The shape is the picture scaled to fit the padded area, placed by its alignment in its own frame,
	 * with no crops.
	 */
	@Test(dataProvider = "reportDpis")
	public void retainShape(int reportDpi) throws JRException
	{
		List<Shape> shapes = export(ScaleImageEnum.RETAIN_SHAPE, NATURAL_WIDTH, NATURAL_HEIGHT, reportDpi);
		List<String> errors = new ArrayList<>();
		for (int i = 0; i < shapes.size(); i++)
		{
			Shape shape = shapes.get(i);
			RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
			HorizontalImageAlignEnum hAlign = H_ALIGNS[i % (H_ALIGNS.length * V_ALIGNS.length) / V_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[i % V_ALIGNS.length];
			String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

			double xFactor = ImageUtil.getXAlignFactor(hAlign);
			double yFactor = ImageUtil.getYAlignFactor(vAlign);
			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			// the natural size on the page, and the alignment factor along each page axis:
			// the image's own left goes to the page's bottom for LEFT, top for RIGHT, right for UPSIDE_DOWN
			double pageNaturalWidth = swapped ? NATURAL_HEIGHT : NATURAL_WIDTH;
			double pageNaturalHeight = swapped ? NATURAL_WIDTH : NATURAL_HEIGHT;
			double pageXFactor;
			double pageYFactor;
			switch (rotation)
			{
				case LEFT:
					pageXFactor = yFactor;
					pageYFactor = 1 - xFactor;
					break;
				case RIGHT:
					pageXFactor = 1 - yFactor;
					pageYFactor = xFactor;
					break;
				case UPSIDE_DOWN:
					pageXFactor = 1 - xFactor;
					pageYFactor = 1 - yFactor;
					break;
				case NONE:
				default:
					pageXFactor = xFactor;
					pageYFactor = yFactor;
					break;
			}
			double ratio = Math.min(AVAILABLE_WIDTH / pageNaturalWidth, AVAILABLE_HEIGHT / pageNaturalHeight);
			double width = pageNaturalWidth * ratio;
			double height = pageNaturalHeight * ratio;

			check(errors, label + " shape left", shape.left, pageXFactor * (AVAILABLE_WIDTH - width), SHAPE_TOLERANCE);
			check(errors, label + " shape top", shape.top, pageYFactor * (AVAILABLE_HEIGHT - height), SHAPE_TOLERANCE);
			check(errors, label + " shape width", shape.width, width, SHAPE_TOLERANCE);
			check(errors, label + " shape height", shape.height, height, SHAPE_TOLERANCE);
			check(errors, label + " crops", shape.cropTop + shape.cropLeft + shape.cropBottom + shape.cropRight, 0, 0);
		}
		assertNoErrors(errors);
	}

	private List<Shape> export(ScaleImageEnum scaleImage, double naturalWidth, double naturalHeight, int reportDpi) throws JRException
	{
		int columns = H_ALIGNS.length * V_ALIGNS.length;
		// report pixels per point
		int scale = reportDpi / JasperPrint.DEFAULT_REPORT_DPI;

		JasperPrint print = new JasperPrint();
		print.setName("RtfImageGeometry");
		print.setDpi(reportDpi);
		print.setPageWidth(scale * columns * (BOX_WIDTH + GAP));
		print.setPageHeight(scale * ROTATIONS.length * (BOX_HEIGHT + GAP));

		JRBasePrintPage page = new JRBasePrintPage();
		FractionalSizeRenderer renderer = new FractionalSizeRenderer(naturalWidth, naturalHeight);
		for (int r = 0; r < ROTATIONS.length; r++)
		{
			for (int c = 0; c < columns; c++)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(scale * c * (BOX_WIDTH + GAP));
				image.setY(scale * r * (BOX_HEIGHT + GAP));
				image.setWidth(scale * BOX_WIDTH);
				image.setHeight(scale * BOX_HEIGHT);
				image.getLineBox().setPadding(scale * PADDING);
				image.setScaleImage(scaleImage);
				image.setRotation(ROTATIONS[r]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderer);
				page.addElement(image);
			}
		}
		print.addPage(page);

		StringWriter out = new StringWriter();
		JRRtfExporter exporter = new JRRtfExporter(new SimpleJasperReportsContext());
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleWriterExporterOutput(out));
		exporter.exportReport();

		List<Shape> shapes = new ArrayList<>();
		Matcher matcher = SHAPE.matcher(out.toString());
		while (matcher.find())
		{
			int index = shapes.size();
			// the element's padded area, in points
			double areaLeft = index % columns * (BOX_WIDTH + GAP) + PADDING;
			double areaTop = index / columns * (BOX_HEIGHT + GAP) + PADDING;

			Shape shape = new Shape();
			double left = twips(matcher.group(1));
			double right = twips(matcher.group(2));
			double top = twips(matcher.group(3));
			double bottom = twips(matcher.group(4));
			shape.left = left - areaLeft;
			shape.top = top - areaTop;
			shape.width = right - left;
			shape.height = bottom - top;
			shape.cropTop = Integer.parseInt(matcher.group(5)) / 65536d;
			shape.cropLeft = Integer.parseInt(matcher.group(6)) / 65536d;
			shape.cropBottom = Integer.parseInt(matcher.group(7)) / 65536d;
			shape.cropRight = Integer.parseInt(matcher.group(8)) / 65536d;
			shapes.add(shape);
		}
		Assert.assertEquals(shapes.size(), ROTATIONS.length * columns, "pictures, one per image");
		return shapes;
	}

	private static double twips(String value)
	{
		return Integer.parseInt(value) / 20d;
	}

	private static void check(List<String> errors, String what, double actual, double expected, double tolerance)
	{
		if (Math.abs(actual - expected) > tolerance)
		{
			errors.add(String.format("%s: %.3f, expected %.3f", what, actual, expected));
		}
	}

	private static void assertNoErrors(List<String> errors)
	{
		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}
}
