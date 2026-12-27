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
package net.sf.jasperreports.engine.export.ooxml;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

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
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;

/**
 * Tests that CLIP and RETAIN_SHAPE images exported to DOCX are written as frames holding just the visible
 * part of the picture, at its fractional size and position, rather than as frames the size of the image box
 * with fillRect insets, which LibreOffice ignores.
 * <p>
 * The geometry is read back from word/document.xml: the frame's position (wp:posOffset) and size
 * (wp:extent), in EMU, its rotation (a:xfrm rot, in 1/60000 degrees), the part of the picture cropped
 * away (a:srcRect, fractions of the picture in 1/100000 units) and the fillRect insets, which must be zero.
 * The frame turns about its centre, so the area it covers on the page is the frame, turned 90 degrees
 * about its centre for 90 and 270 degree rotations.
 * <p>
 * The expected geometry follows the image model: the picture is aligned in its own frame, which is the
 * padded area with its width and height swapped for 90 and 270 degree rotations; the part inside that frame
 * is shown, and the frame is then turned onto the padded area, its top-left corner ending up bottom-left
 * for Left rotation, top-right for Right and bottom-right for UpsideDown.
 * <p>
 * Every image is 120 x 80 with 4 padding, so 112 x 72 is available to it. The natural size is the fractional
 * 50.6 x 30.3, so that rounding shows, or 150.6 x 90.3 for a CLIP image larger than its box, which is cropped:
 * in both directions unrotated, and only across its width when turned 90 degrees, its height fitting in 112.
 * <p>
 * The vertical offset is relative to the paragraph in the cell. Word and LibreOffice start the paragraphs of
 * a table row the largest top padding plus top border width in the row below the top of the row, and draw the
 * top of the row half the cell's own top border above the cell's edge, so the paragraph starts that maximum
 * less half the cell's own top border below the image's top edge. A top border doesn't take space from the
 * picture, which is placed in the padded area as in the other exporters.
 */
public class DocxImageGeometryTest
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

	private static final double EMU_PER_POINT = 12700;

	// EMU are truncated, about 0.0001 pt, and srcRect crops are rounded to 1/100000 of the picture
	private static final double TOLERANCE = 0.01;
	private static final double CROP_TOLERANCE = 0.00002;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	private static final Pattern PICTURE = Pattern.compile(
		"<wp:positionH relativeFrom=\"column\">\\s*<wp:posOffset>(-?\\d+)</wp:posOffset>"
		+ ".*?<wp:positionV relativeFrom=\"paragraph\">\\s*<wp:posOffset>(-?\\d+)</wp:posOffset>"
		+ ".*?<wp:extent cx=\"(\\d+)\" cy=\"(\\d+)\"/>"
		+ ".*?<a:srcRect l=\"(-?\\d+)\" t=\"(-?\\d+)\" r=\"(-?\\d+)\" b=\"(-?\\d+)\"/>"
		+ "<a:stretch><a:fillRect l=\"(-?\\d+)\" t=\"(-?\\d+)\" r=\"(-?\\d+)\" b=\"(-?\\d+)\"/>"
		+ ".*?<a:xfrm rot=\"(-?\\d+)\">",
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
	 * One exported picture: its frame in points, before rotation, its rotation in degrees,
	 * and its srcRect crops and fillRect insets as fractions.
	 */
	private static class Picture
	{
		double x, y, width, height;
		double angle;
		double srcLeft, srcTop, srcRight, srcBottom;
		double fillLeft, fillTop, fillRight, fillBottom;
	}

	/**
	 * The report DPIs the tests run at. At 144 every length in report pixels is doubled, so the page is physically
	 * the same and so must be the pictures: a natural size is in points, whatever the report DPI.
	 */
	@DataProvider
	public Object[][] reportDpis()
	{
		return new Object[][] {{72}, {144}};
	}

	/**
	 * The picture is shown at its natural size, at the offset its alignment gives in its own frame;
	 * it fits in the box, so nothing is cropped.
	 */
	@Test(dataProvider = "reportDpis")
	public void clip(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP, NATURAL_WIDTH, NATURAL_HEIGHT, 0, reportDpi);
	}

	/**
	 * Same as {@link #clip()}, with a 4 point border: the picture stays in the padded area.
	 */
	@Test(dataProvider = "reportDpis")
	public void clipBorder(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP, NATURAL_WIDTH, NATURAL_HEIGHT, 4f, reportDpi);
	}

	/**
	 * The picture is larger than its box, so only the part its alignment puts in the box is shown,
	 * and the rest is cropped.
	 */
	@Test(dataProvider = "reportDpis")
	public void clipLarge(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP, LARGE_NATURAL_WIDTH, LARGE_NATURAL_HEIGHT, 0, reportDpi);
	}

	/**
	 * The picture is scaled to fit its frame, keeping its aspect ratio, and placed by its alignment
	 * in its own frame.
	 */
	@Test(dataProvider = "reportDpis")
	public void retainShape(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.RETAIN_SHAPE, NATURAL_WIDTH, NATURAL_HEIGHT, 0, reportDpi);
	}

	/**
	 * Same as {@link #retainShape()}, with a 0.5 point border, which used to be rounded to 1 point.
	 */
	@Test(dataProvider = "reportDpis")
	public void retainShapeBorder(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.RETAIN_SHAPE, NATURAL_WIDTH, NATURAL_HEIGHT, 0.5f, reportDpi);
	}

	/**
	 * Top aligned CLIP pictures in one table row whose cells have different top paddings and borders:
	 * each picture's top is its own top padding below its image's top edge.
	 */
	@Test
	public void mixedBordersInRow() throws JRException, IOException
	{
		int[] paddings = {4, 4, 10, 0, 2, 12};
		float[] borders = {0.5f, 4f, 0.5f, 2f, 6f, 8f};

		JasperPrint print = new JasperPrint();
		print.setName("DocxImageGeometry");
		print.setPageWidth(paddings.length * (BOX_WIDTH + GAP));
		print.setPageHeight(BOX_HEIGHT + GAP);

		JRBasePrintPage page = new JRBasePrintPage();
		FractionalSizeRenderer renderer = new FractionalSizeRenderer(NATURAL_WIDTH, NATURAL_HEIGHT);
		float rowMaxTopPadding = 0;
		for (int c = 0; c < paddings.length; c++)
		{
			JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
			image.setX(c * (BOX_WIDTH + GAP));
			image.setY(0);
			image.setWidth(BOX_WIDTH);
			image.setHeight(BOX_HEIGHT);
			image.getLineBox().setPadding(paddings[c]);
			image.getLineBox().getPen().setLineWidth(borders[c]);
			image.setScaleImage(ScaleImageEnum.CLIP);
			image.setHorizontalImageAlign(HorizontalImageAlignEnum.LEFT);
			image.setVerticalImageAlign(VerticalImageAlignEnum.TOP);
			image.setRenderer(renderer);
			page.addElement(image);
			rowMaxTopPadding = Math.max(rowMaxTopPadding, paddings[c] + borders[c]);
		}
		print.addPage(page);

		List<Picture> pictures = readPictures(print);
		Assert.assertEquals(pictures.size(), paddings.length, "pictures, one per image");
		List<String> errors = new ArrayList<>();
		for (int c = 0; c < paddings.length; c++)
		{
			Picture picture = pictures.get(c);
			String label = "padding " + paddings[c] + ", border " + borders[c];
			check(errors, label + " top", picture.y + rowMaxTopPadding - borders[c] / 2, paddings[c], TOLERANCE);
			check(errors, label + " height", picture.height, NATURAL_HEIGHT, TOLERANCE);
		}
		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	private void checkPictures(ScaleImageEnum scaleImage, double naturalWidth, double naturalHeight, float border, int reportDpi) throws JRException, IOException
	{
		List<Picture> pictures = export(scaleImage, naturalWidth, naturalHeight, border, reportDpi);
		// the paragraph starts the padding and half the border below the image's top edge (all cells alike),
		// so this is where the padded area starts, relative to the paragraph
		double paddedAreaY = -border / 2d;
		List<String> errors = new ArrayList<>();
		for (int i = 0; i < pictures.size(); i++)
		{
			Picture picture = pictures.get(i);
			RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
			HorizontalImageAlignEnum hAlign = H_ALIGNS[i % (H_ALIGNS.length * V_ALIGNS.length) / V_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[i % V_ALIGNS.length];
			String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
			double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;

			double ratio = scaleImage == ScaleImageEnum.RETAIN_SHAPE
				? Math.min(frameWidth / naturalWidth, frameHeight / naturalHeight)
				: 1;
			double width = naturalWidth * ratio;
			double height = naturalHeight * ratio;

			// the picture in its own frame, and the part of it inside the frame
			double imageX = ImageUtil.getXAlignFactor(hAlign) * (frameWidth - width);
			double imageY = ImageUtil.getYAlignFactor(vAlign) * (frameHeight - height);
			double visibleX = Math.max(0, imageX);
			double visibleY = Math.max(0, imageY);
			double visibleWidth = Math.min(frameWidth, imageX + width) - visibleX;
			double visibleHeight = Math.min(frameHeight, imageY + height) - visibleY;

			check(errors, label + " rotation", picture.angle, angle(rotation), 0);
			check(errors, label + " fillRect left", picture.fillLeft, 0, 0);
			check(errors, label + " fillRect top", picture.fillTop, 0, 0);
			check(errors, label + " fillRect right", picture.fillRight, 0, 0);
			check(errors, label + " fillRect bottom", picture.fillBottom, 0, 0);

			check(errors, label + " frame width", picture.width, visibleWidth, TOLERANCE);
			check(errors, label + " frame height", picture.height, visibleHeight, TOLERANCE);
			check(errors, label + " srcRect left", picture.srcLeft, (visibleX - imageX) / width, CROP_TOLERANCE);
			check(errors, label + " srcRect top", picture.srcTop, (visibleY - imageY) / height, CROP_TOLERANCE);
			check(errors, label + " srcRect right", picture.srcRight, (imageX + width - visibleX - visibleWidth) / width, CROP_TOLERANCE);
			check(errors, label + " srcRect bottom", picture.srcBottom, (imageY + height - visibleY - visibleHeight) / height, CROP_TOLERANCE);

			// where the visible part lands on the padded area, from two opposite corners
			double[] corner1 = toPaddedArea(rotation, visibleX, visibleY);
			double[] corner2 = toPaddedArea(rotation, visibleX + visibleWidth, visibleY + visibleHeight);
			double expectedLeft = Math.min(corner1[0], corner2[0]);
			double expectedTop = Math.min(corner1[1], corner2[1]);
			double expectedRight = Math.max(corner1[0], corner2[0]);
			double expectedBottom = Math.max(corner1[1], corner2[1]);

			// the area the frame covers on the page, turned about its centre
			double centerX = picture.x + picture.width / 2;
			double centerY = picture.y - paddedAreaY + picture.height / 2;
			double coveredWidth = swapped ? picture.height : picture.width;
			double coveredHeight = swapped ? picture.width : picture.height;
			check(errors, label + " left", centerX - coveredWidth / 2, expectedLeft, TOLERANCE);
			check(errors, label + " top", centerY - coveredHeight / 2, expectedTop, TOLERANCE);
			check(errors, label + " right", centerX + coveredWidth / 2, expectedRight, TOLERANCE);
			check(errors, label + " bottom", centerY + coveredHeight / 2, expectedBottom, TOLERANCE);
		}
		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	/**
	 * The clockwise rotation the frame is written with, in degrees.
	 */
	private static double angle(RotationEnum rotation)
	{
		switch (rotation)
		{
			case LEFT:
				return -90;
			case RIGHT:
				return 90;
			case UPSIDE_DOWN:
				return 180;
			case NONE:
			default:
				return 0;
		}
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

	private List<Picture> export(ScaleImageEnum scaleImage, double naturalWidth, double naturalHeight, float border, int reportDpi) throws JRException, IOException
	{
		int columns = H_ALIGNS.length * V_ALIGNS.length;
		// report pixels per point
		int scale = reportDpi / JasperPrint.DEFAULT_REPORT_DPI;

		JasperPrint print = new JasperPrint();
		print.setName("DocxImageGeometry");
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
				image.getLineBox().getPen().setLineWidth(scale * border);
				image.setScaleImage(scaleImage);
				image.setRotation(ROTATIONS[r]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderer);
				page.addElement(image);
			}
		}
		print.addPage(page);

		List<Picture> pictures = readPictures(print);
		Assert.assertEquals(pictures.size(), ROTATIONS.length * columns, "pictures, one per image");
		return pictures;
	}

	private static List<Picture> readPictures(JasperPrint print) throws JRException, IOException
	{
		// pictures come in document order, which is the order the images were added in
		List<Picture> pictures = new ArrayList<>();
		Matcher matcher = PICTURE.matcher(exportDocument(print));
		while (matcher.find())
		{
			Picture picture = new Picture();
			picture.x = Long.parseLong(matcher.group(1)) / EMU_PER_POINT;
			picture.y = Long.parseLong(matcher.group(2)) / EMU_PER_POINT;
			picture.width = Long.parseLong(matcher.group(3)) / EMU_PER_POINT;
			picture.height = Long.parseLong(matcher.group(4)) / EMU_PER_POINT;
			picture.srcLeft = Integer.parseInt(matcher.group(5)) / 100000d;
			picture.srcTop = Integer.parseInt(matcher.group(6)) / 100000d;
			picture.srcRight = Integer.parseInt(matcher.group(7)) / 100000d;
			picture.srcBottom = Integer.parseInt(matcher.group(8)) / 100000d;
			picture.fillLeft = Integer.parseInt(matcher.group(9)) / 100000d;
			picture.fillTop = Integer.parseInt(matcher.group(10)) / 100000d;
			picture.fillRight = Integer.parseInt(matcher.group(11)) / 100000d;
			picture.fillBottom = Integer.parseInt(matcher.group(12)) / 100000d;
			picture.angle = Integer.parseInt(matcher.group(13)) / 60000d;
			pictures.add(picture);
		}
		return pictures;
	}

	private static String exportDocument(JasperPrint print) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRDocxExporter exporter = new JRDocxExporter(new SimpleJasperReportsContext());
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray())))
		{
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null)
			{
				if ("word/document.xml".equals(entry.getName()))
				{
					ByteArrayOutputStream document = new ByteArrayOutputStream();
					byte[] buffer = new byte[8192];
					int read;
					while ((read = zip.read(buffer)) > 0)
					{
						document.write(buffer, 0, read);
					}
					return new String(document.toByteArray(), StandardCharsets.UTF_8);
				}
			}
		}
		Assert.fail("word/document.xml not found");
		return null;
	}

	private static void check(List<String> errors, String what, double actual, double expected, double tolerance)
	{
		if (Math.abs(actual - expected) > tolerance)
		{
			errors.add(String.format("%s: %.5f, expected %.5f", what, actual, expected));
		}
	}
}
