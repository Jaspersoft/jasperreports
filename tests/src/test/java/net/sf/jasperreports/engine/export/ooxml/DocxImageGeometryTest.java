/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * http://www.jaspersoft.com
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
 * Tests that CLIP and RETAIN_SHAPE images exported to DOCX get the fractional size and position
 * their natural size and alignment call for, rather than whole points.
 * <p>
 * The geometry is read back from word/document.xml: the picture frame (wp:extent, in EMU)
 * and the fillRect insets (fractions of the frame, in 1/100000 units). The picture is stretched
 * to the frame less its insets, so in the frame its width is the frame width times
 * (1 - left - right), and its left gap is the left inset times the frame width; the same goes
 * for the height. The insets are in the picture's own frame, before rotation, so for 90 and 270
 * degree rotations the frame is the padded area with its width and height swapped.
 * <p>
 * Every image is 120 x 80 with 4 padding, so 112 x 72 is available to it,
 * and its natural size is the fractional 50.6 x 30.3, so that rounding shows.
 */
public class DocxImageGeometryTest
{
	private static final double NATURAL_WIDTH = 50.6;
	private static final double NATURAL_HEIGHT = 30.3;

	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;
	private static final int AVAILABLE_WIDTH = BOX_WIDTH - 2 * PADDING;
	private static final int AVAILABLE_HEIGHT = BOX_HEIGHT - 2 * PADDING;
	private static final int GAP = 10;

	private static final double EMU_PER_POINT = 12700;

	// insets are truncated to 1/100000 of the frame: about 0.001 pt here
	private static final double INSET_TOLERANCE = 0.01;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	private static final Pattern PICTURE = Pattern.compile(
		"<wp:extent cx=\"(\\d+)\" cy=\"(\\d+)\"/>"
		+ ".*?<a:fillRect l=\"(-?\\d+)\" t=\"(-?\\d+)\" r=\"(-?\\d+)\" b=\"(-?\\d+)\"/>",
		Pattern.DOTALL
		);

	/**
	 * Black rectangle; only its natural size matters here.
	 */
	private static class FractionalSizeRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return new SimpleDimension2D(NATURAL_WIDTH, NATURAL_HEIGHT);
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
		}
	}

	/**
	 * One exported picture: its frame in points, and its fillRect insets as fractions of the frame.
	 */
	private static class Picture
	{
		double frameWidth, frameHeight;
		double left, top, right, bottom;
	}

	/**
	 * The picture is shown at its natural size, at the offset its alignment gives in its own frame;
	 * the insets are negative where it is larger than the frame.
	 */
	@Test
	public void clip() throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.CLIP);
	}

	/**
	 * The picture is scaled to fit its frame, keeping its aspect ratio, and placed by its alignment
	 * in its own frame.
	 */
	@Test
	public void retainShape() throws JRException, IOException
	{
		checkPictures(ScaleImageEnum.RETAIN_SHAPE);
	}

	private void checkPictures(ScaleImageEnum scaleImage) throws JRException, IOException
	{
		List<Picture> pictures = export(scaleImage);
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
			check(errors, label + " frame width", picture.frameWidth, frameWidth, 0);
			check(errors, label + " frame height", picture.frameHeight, frameHeight, 0);

			double ratio = scaleImage == ScaleImageEnum.RETAIN_SHAPE
				? Math.min(frameWidth / NATURAL_WIDTH, frameHeight / NATURAL_HEIGHT)
				: 1;
			double width = NATURAL_WIDTH * ratio;
			double height = NATURAL_HEIGHT * ratio;

			check(errors, label + " picture width", frameWidth * (1 - picture.left - picture.right), width, INSET_TOLERANCE);
			check(errors, label + " picture height", frameHeight * (1 - picture.top - picture.bottom), height, INSET_TOLERANCE);
			check(errors, label + " picture left gap", picture.left * frameWidth,
				ImageUtil.getXAlignFactor(hAlign) * (frameWidth - width), INSET_TOLERANCE);
			check(errors, label + " picture top gap", picture.top * frameHeight,
				ImageUtil.getYAlignFactor(vAlign) * (frameHeight - height), INSET_TOLERANCE);
		}
		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	private List<Picture> export(ScaleImageEnum scaleImage) throws JRException, IOException
	{
		int columns = H_ALIGNS.length * V_ALIGNS.length;

		JasperPrint print = new JasperPrint();
		print.setName("DocxImageGeometry");
		print.setPageWidth(columns * (BOX_WIDTH + GAP));
		print.setPageHeight(ROTATIONS.length * (BOX_HEIGHT + GAP));

		JRBasePrintPage page = new JRBasePrintPage();
		FractionalSizeRenderer renderer = new FractionalSizeRenderer();
		for (int r = 0; r < ROTATIONS.length; r++)
		{
			for (int c = 0; c < columns; c++)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(c * (BOX_WIDTH + GAP));
				image.setY(r * (BOX_HEIGHT + GAP));
				image.setWidth(BOX_WIDTH);
				image.setHeight(BOX_HEIGHT);
				image.getLineBox().setPadding(PADDING);
				image.setScaleImage(scaleImage);
				image.setRotation(ROTATIONS[r]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderer);
				page.addElement(image);
			}
		}
		print.addPage(page);

		// pictures come in document order, which is the order the images were added in
		List<Picture> pictures = new ArrayList<>();
		Matcher matcher = PICTURE.matcher(exportDocument(print));
		while (matcher.find())
		{
			Picture picture = new Picture();
			picture.frameWidth = Long.parseLong(matcher.group(1)) / EMU_PER_POINT;
			picture.frameHeight = Long.parseLong(matcher.group(2)) / EMU_PER_POINT;
			picture.left = Integer.parseInt(matcher.group(3)) / 100000d;
			picture.top = Integer.parseInt(matcher.group(4)) / 100000d;
			picture.right = Integer.parseInt(matcher.group(5)) / 100000d;
			picture.bottom = Integer.parseInt(matcher.group(6)) / 100000d;
			pictures.add(picture);
		}
		Assert.assertEquals(pictures.size(), ROTATIONS.length * columns, "pictures, one per image");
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
			errors.add(String.format("%s: %.3f, expected %.3f", what, actual, expected));
		}
	}
}
