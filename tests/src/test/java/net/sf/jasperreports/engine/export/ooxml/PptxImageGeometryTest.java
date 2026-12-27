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
 * Tests that CLIP and RETAIN_SHAPE images exported to PPTX are placed in their frame with an a:srcRect crop,
 * negative where the picture is smaller than the frame, rather than with a:fillRect insets,
 * which LibreOffice ignores, stretching the picture to the whole frame.
 * <p>
 * The geometry is read back from ppt/slides/slide1.xml: the frame's position (a:off) and size (a:ext),
 * in EMU, its rotation (a:xfrm rot, in 1/60000 degrees), the srcRect crops (fractions of the picture,
 * in 1/100000 units) and the fillRect, which must have no insets.
 * The picture is stretched so that the part of it srcRect leaves fills the frame, so it spans
 * frame width / (1 - left - right), and a negative left crop leaves a gap of -left picture widths.
 * <p>
 * The frame is the padded area, with its width and height swapped for 90 and 270 degree rotations,
 * about the same centre; the picture, scaled to fit that frame for RETAIN_SHAPE, is aligned in it.
 * Every image is 120 x 80 with 4 padding, so 112 x 72 is available to it. The natural size is the fractional
 * 50.6 x 30.3, so that rounding shows, or 150.6 x 90.3 for a CLIP image larger than its box, which is cropped.
 */
public class PptxImageGeometryTest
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

	// EMU are whole numbers, about 0.0001 pt, and srcRect crops are rounded to 1/100000 of the picture
	private static final double TOLERANCE = 0.01;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	private static final Pattern PICTURE = Pattern.compile(
		"<p:pic>.*?<a:srcRect(?: l=\"(-?\\d+)\" t=\"(-?\\d+)\" r=\"(-?\\d+)\" b=\"(-?\\d+)\")?/>"
		+ "<a:stretch><a:fillRect(?: l=\"(-?\\d+)\" t=\"(-?\\d+)\" r=\"(-?\\d+)\" b=\"(-?\\d+)\")?/></a:stretch>"
		+ ".*?<a:xfrm rot=\"(-?\\d+)\">\\s*<a:off x=\"(-?\\d+)\" y=\"(-?\\d+)\"/>\\s*<a:ext cx=\"(\\d+)\" cy=\"(\\d+)\"/>",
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
	 * One exported picture: its frame in points, before rotation and relative to the element's padded area,
	 * its rotation in degrees, and its srcRect crops and fillRect insets as fractions.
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
	 * The picture fits in its box: srcRect pads it to the frame, at its natural size and the offset
	 * its alignment gives in its own frame.
	 */
	@Test(dataProvider = "reportDpis")
	public void clip(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP, NATURAL_WIDTH, NATURAL_HEIGHT, reportDpi);
	}

	/**
	 * The picture is larger than its box: srcRect crops it to the part its alignment puts in the frame.
	 */
	@Test(dataProvider = "reportDpis")
	public void clipLarge(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP, LARGE_NATURAL_WIDTH, LARGE_NATURAL_HEIGHT, reportDpi);
	}

	/**
	 * The picture is scaled to fit its frame, keeping its aspect ratio, at its exact fractional size,
	 * and srcRect pads it to the frame at the offset its alignment gives in its own frame.
	 */
	@Test(dataProvider = "reportDpis")
	public void retainShape(int reportDpi) throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.RETAIN_SHAPE, NATURAL_WIDTH, NATURAL_HEIGHT, reportDpi);
	}

	private void checkPictures(ScaleImageEnum scaleImage, double naturalWidth, double naturalHeight, int reportDpi) throws JRException, IOException
	{
		List<Picture> pictures = export(scaleImage, naturalWidth, naturalHeight, reportDpi);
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

			check(errors, label + " rotation", picture.angle, angle(rotation), 0);
			check(errors, label + " fillRect left", picture.fillLeft, 0, 0);
			check(errors, label + " fillRect top", picture.fillTop, 0, 0);
			check(errors, label + " fillRect right", picture.fillRight, 0, 0);
			check(errors, label + " fillRect bottom", picture.fillBottom, 0, 0);

			// the frame, about the padded area's centre
			check(errors, label + " frame left", picture.x, (AVAILABLE_WIDTH - frameWidth) / 2, TOLERANCE);
			check(errors, label + " frame top", picture.y, (AVAILABLE_HEIGHT - frameHeight) / 2, TOLERANCE);
			check(errors, label + " frame width", picture.width, frameWidth, TOLERANCE);
			check(errors, label + " frame height", picture.height, frameHeight, TOLERANCE);

			// the picture's size in the frame: its natural size, or scaled to fit the frame for RETAIN_SHAPE
			double ratio = scaleImage == ScaleImageEnum.RETAIN_SHAPE
				? Math.min(frameWidth / naturalWidth, frameHeight / naturalHeight)
				: 1;
			double width = naturalWidth * ratio;
			double height = naturalHeight * ratio;

			// the picture, stretched so that the part srcRect leaves fills the frame
			double pictureWidth = frameWidth / (1 - picture.srcLeft - picture.srcRight);
			double pictureHeight = frameHeight / (1 - picture.srcTop - picture.srcBottom);
			check(errors, label + " picture width", pictureWidth, width, TOLERANCE);
			check(errors, label + " picture height", pictureHeight, height, TOLERANCE);
			check(errors, label + " picture left gap", - picture.srcLeft * pictureWidth,
				ImageUtil.getXAlignFactor(hAlign) * (frameWidth - width), TOLERANCE);
			check(errors, label + " picture top gap", - picture.srcTop * pictureHeight,
				ImageUtil.getYAlignFactor(vAlign) * (frameHeight - height), TOLERANCE);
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

	private List<Picture> export(ScaleImageEnum scaleImage, double naturalWidth, double naturalHeight, int reportDpi) throws JRException, IOException
	{
		int columns = H_ALIGNS.length * V_ALIGNS.length;
		// report pixels per point
		int scale = reportDpi / JasperPrint.DEFAULT_REPORT_DPI;

		JasperPrint print = new JasperPrint();
		print.setName("PptxImageGeometry");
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

		// pictures come in slide order, which is the order the images were added in
		List<Picture> pictures = new ArrayList<>();
		Matcher matcher = PICTURE.matcher(exportSlide(print));
		while (matcher.find())
		{
			int index = pictures.size();
			// the element's padded area, in points
			double areaLeft = index % columns * (BOX_WIDTH + GAP) + PADDING;
			double areaTop = index / columns * (BOX_HEIGHT + GAP) + PADDING;

			Picture picture = new Picture();
			picture.srcLeft = fraction(matcher.group(1));
			picture.srcTop = fraction(matcher.group(2));
			picture.srcRight = fraction(matcher.group(3));
			picture.srcBottom = fraction(matcher.group(4));
			picture.fillLeft = fraction(matcher.group(5));
			picture.fillTop = fraction(matcher.group(6));
			picture.fillRight = fraction(matcher.group(7));
			picture.fillBottom = fraction(matcher.group(8));
			picture.angle = Integer.parseInt(matcher.group(9)) / 60000d;
			picture.x = Long.parseLong(matcher.group(10)) / EMU_PER_POINT - areaLeft;
			picture.y = Long.parseLong(matcher.group(11)) / EMU_PER_POINT - areaTop;
			picture.width = Long.parseLong(matcher.group(12)) / EMU_PER_POINT;
			picture.height = Long.parseLong(matcher.group(13)) / EMU_PER_POINT;
			pictures.add(picture);
		}
		Assert.assertEquals(pictures.size(), ROTATIONS.length * columns, "pictures, one per image");
		return pictures;
	}

	/**
	 * An attribute of a:srcRect or a:fillRect, in 1/100000 units; an absent one is 0.
	 */
	private static double fraction(String value)
	{
		return value == null ? 0 : Integer.parseInt(value) / 100000d;
	}

	private static String exportSlide(JasperPrint print) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRPptxExporter exporter = new JRPptxExporter(new SimpleJasperReportsContext());
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray())))
		{
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null)
			{
				if ("ppt/slides/slide1.xml".equals(entry.getName()))
				{
					ByteArrayOutputStream slide = new ByteArrayOutputStream();
					byte[] buffer = new byte[8192];
					int read;
					while ((read = zip.read(buffer)) > 0)
					{
						slide.write(buffer, 0, read);
					}
					return new String(slide.toByteArray(), StandardCharsets.UTF_8);
				}
			}
		}
		Assert.fail("ppt/slides/slide1.xml not found");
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
