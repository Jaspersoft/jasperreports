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
package net.sf.jasperreports.engine.export.oasis;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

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
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Tests that CLIP and RETAIN_SHAPE images exported to ODT and ODS are shown at the same size and position
 * whatever the image DPI, and that CLIP images are shown at their natural size.
 * <p>
 * The checks are on the outcome rather than on a particular markup. An ODF viewer sizes a PNG with no
 * resolution of its own at 96 pixels per inch, cuts it by the frame style's fo:clip, measured against
 * that size, and scales what is left to fill the frame. The test reads the rasters back to find their
 * pixel size, and computes from them where in the frame the image is shown and at what size.
 * <p>
 * Every image is 120 x 80 with 4 padding, so its frame is 112 x 72, or 72 x 112 for a quarter turn,
 * and its natural size is the fractional 50.6 x 30.3, so that rounding shows.
 * <p>
 * Rasters that state their resolution are written as loaded, and viewers size them by that resolution;
 * they are tested in 121 x 80 images, whose 113 x 72 frames make a quarter turn's centering offset fractional.
 */
public class OdfClipImageTest
{
	private static final double NATURAL_WIDTH = 50.6;
	private static final double NATURAL_HEIGHT = 30.3;

	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;

	// a raster that states its resolution, and the image width that makes its frame sides differ by an odd number
	private static final int RASTER_WIDTH = 151;
	private static final int RASTER_HEIGHT = 93;
	private static final int RASTER_DPI = 288;
	private static final int ODD_BOX_WIDTH = 121;

	// the resolution at which viewers size the rasters, which carry none
	private static final double IMAGE_DATA_DPI = 96;
	// lengths are compared in points, which are report pixels at the default report DPI
	private static final double POINTS_PER_INCH = 72;

	// in points; lengths are written in inches with 4 decimals, about 0.01 points,
	// which the crops can magnify a few times
	private static final double TOLERANCE = 0.05;
	// a raster that states RASTER_DPI is shown RASTER_DPI / IMAGE_DATA_DPI times larger than one that states none,
	// and so are the rounding errors of its fo:clip
	private static final double RASTER_TOLERANCE = TOLERANCE * RASTER_DPI / IMAGE_DATA_DPI;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	// the frame that carries the image and its graphic style, the one with the fo:clip
	private static final Pattern IMAGE_FRAME = Pattern.compile(
		"<draw:frame [^>]*draw:style-name=\"(G\\d+)\"[^>]*svg:width=\"([-\\d.]+)in\" svg:height=\"([-\\d.]+)in\"[^>]*>\\s*<draw:image\\s+xlink:href=\"([^\"]+)\"");
	// the ODT image frame's position in the frame around it, which centers a quarter turned image
	private static final Pattern ODT_IMAGE_FRAME_POSITION = Pattern.compile(
		"<draw:frame [^>]*draw:style-name=\"G\\d+\" svg:x=\"([-\\d.]+)in\" svg:y=\"([-\\d.]+)in\"");
	private static final Pattern GRAPHIC_STYLE = Pattern.compile(
		"<style:style style:name=\"(G\\d+)\"[^>]*>\\s*<style:graphic-properties[^>]*fo:clip=\"rect\\(([^)]*)\\)\"");

	/**
	 * Black rectangle with a red corner, scaled to the rectangle it is given, as barcode renderers are.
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
			grx.setColor(Color.RED);
			grx.fill(new Rectangle2D.Double(rectangle.getX(), rectangle.getY(), rectangle.getWidth() / 4, rectangle.getHeight() / 4));
		}
	}

	/**
	 * Where the image is shown inside its frame, and at what size, in points.
	 */
	private static class ShownImage
	{
		double frameWidth;
		double frameHeight;
		double left;
		double top;
		double width;
		double height;
	}

	@DataProvider
	public Object[][] formats()
	{
		return new Object[][] {
			{"odt", ScaleImageEnum.CLIP},
			{"ods", ScaleImageEnum.CLIP},
			{"odt", ScaleImageEnum.RETAIN_SHAPE},
			{"ods", ScaleImageEnum.RETAIN_SHAPE},
		};
	}

	/**
	 * The formats, at two report DPIs. At 144 every length in report pixels is doubled, so the page is physically
	 * the same and so must be the images: a natural size is in points, whatever the report DPI.
	 */
	@DataProvider
	public Object[][] formatsAndReportDpis()
	{
		List<Object[]> cases = new ArrayList<>();
		for (int reportDpi : new int[] {72, 144})
		{
			for (Object[] formatAndScale : formats())
			{
				cases.add(new Object[] {formatAndScale[0], formatAndScale[1], reportDpi});
			}
		}
		return cases.toArray(new Object[cases.size()][]);
	}

	/**
	 * At image DPI 72 the rasters have a pixel per point, rounded down, and at 300 dpi about 4.2.
	 * Either way, each image must be shown where and as large as at the other DPI, and a CLIP image
	 * at its natural size, at one of the three positions its alignment can give.
	 */
	@Test(dataProvider = "formatsAndReportDpis")
	public void sameAtAnyImageDpi(String format, ScaleImageEnum scaleImage, int reportDpi) throws Exception
	{
		List<ShownImage> at72 = shownImages(export(format, scaleImage, 72, FractionalSizeRenderer::new, BOX_WIDTH, reportDpi), IMAGE_DATA_DPI);
		List<ShownImage> at300 = shownImages(export(format, scaleImage, 300, FractionalSizeRenderer::new, BOX_WIDTH, reportDpi), IMAGE_DATA_DPI);

		int count = ROTATIONS.length * H_ALIGNS.length * V_ALIGNS.length;
		Assert.assertEquals(at72.size(), count, "images at 72 dpi");
		Assert.assertEquals(at300.size(), count, "images at 300 dpi");

		List<String> errors = new ArrayList<>();
		for (int i = 0; i < count; i++)
		{
			ShownImage a = at72.get(i);
			ShownImage b = at300.get(i);
			String label = "image " + i;

			check(errors, label + " left at 300 dpi", b.left, a.left, TOLERANCE);
			check(errors, label + " top at 300 dpi", b.top, a.top, TOLERANCE);
			check(errors, label + " width at 300 dpi", b.width, a.width, TOLERANCE);
			check(errors, label + " height at 300 dpi", b.height, a.height, TOLERANCE);

			if (scaleImage == ScaleImageEnum.CLIP)
			{
				for (ShownImage shown : new ShownImage[] {a, b})
				{
					String dpi = shown == a ? " at 72 dpi" : " at 300 dpi";
					check(errors, label + " width" + dpi, shown.width, NATURAL_WIDTH, TOLERANCE);
					check(errors, label + " height" + dpi, shown.height, NATURAL_HEIGHT, TOLERANCE);
					checkAligned(errors, label + " left" + dpi, shown.left, shown.frameWidth - NATURAL_WIDTH, TOLERANCE);
					checkAligned(errors, label + " top" + dpi, shown.top, shown.frameHeight - NATURAL_HEIGHT, TOLERANCE);
				}
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values in " + format + " " + scaleImage.getName()
			+ ":\n" + String.join("\n", errors));
	}

	@DataProvider
	public Object[][] rastersWithResolution()
	{
		List<Object[]> cases = new ArrayList<>();
		for (Object[] formatAndScale : formats())
		{
			for (String imageFormat : new String[] {"png", "jpeg"})
			{
				cases.add(new Object[] {formatAndScale[0], formatAndScale[1], imageFormat});
			}
		}
		return cases.toArray(new Object[cases.size()][]);
	}

	/**
	 * A raster whose data states its resolution, in a PNG pHYs chunk or a JPEG JFIF segment, has its pixel count
	 * as natural size, and the fo:clip must be measured against its size at its own resolution: a CLIP image is shown
	 * at its natural size and a RETAIN_SHAPE image fitted to its frame, at one of the positions its alignment can give.
	 * In ODT, a quarter turned image must also stay centered when the frame sides differ by an odd number.
	 */
	@Test(dataProvider = "rastersWithResolution")
	public void rasterWithResolution(String format, ScaleImageEnum scaleImage, String imageFormat) throws Exception
	{
		byte[] data = raster(imageFormat);
		Map<String, byte[]> files = export(format, scaleImage, 72, () -> SimpleDataRenderer.getInstance(data), ODD_BOX_WIDTH, JasperPrint.DEFAULT_REPORT_DPI);
		List<ShownImage> shownImages = shownImages(files, RASTER_DPI);

		int count = ROTATIONS.length * H_ALIGNS.length * V_ALIGNS.length;
		Assert.assertEquals(shownImages.size(), count, "images");

		List<String> errors = new ArrayList<>();
		for (int i = 0; i < count; i++)
		{
			ShownImage shown = shownImages.get(i);
			String label = "image " + i;

			double ratio =
				scaleImage == ScaleImageEnum.CLIP
				? 1
				: Math.min(shown.frameWidth / RASTER_WIDTH, shown.frameHeight / RASTER_HEIGHT);
			check(errors, label + " width", shown.width, RASTER_WIDTH * ratio, RASTER_TOLERANCE);
			check(errors, label + " height", shown.height, RASTER_HEIGHT * ratio, RASTER_TOLERANCE);
			checkAligned(errors, label + " left", shown.left, shown.frameWidth - RASTER_WIDTH * ratio, RASTER_TOLERANCE);
			checkAligned(errors, label + " top", shown.top, shown.frameHeight - RASTER_HEIGHT * ratio, RASTER_TOLERANCE);
		}

		if ("odt".equals(format))
		{
			String content = new String(files.get("content.xml"), StandardCharsets.UTF_8);
			Matcher position = ODT_IMAGE_FRAME_POSITION.matcher(content);
			double frameWidth = ODD_BOX_WIDTH - 2 * PADDING;
			double frameHeight = BOX_HEIGHT - 2 * PADDING;
			for (int i = 0; i < count; i++)
			{
				Assert.assertTrue(position.find(), "no position for image " + i);
				RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
				boolean quarterTurn = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
				double offset = quarterTurn ? (frameWidth - frameHeight) / 2 : 0;
				check(errors, "image " + i + " x", Double.parseDouble(position.group(1)) * POINTS_PER_INCH, offset, TOLERANCE);
				check(errors, "image " + i + " y", Double.parseDouble(position.group(2)) * POINTS_PER_INCH, - offset, TOLERANCE);
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values in " + format + " " + scaleImage.getName()
			+ " " + imageFormat + ":\n" + String.join("\n", errors));
	}

	/**
	 * A RASTER_WIDTH x RASTER_HEIGHT raster whose data states RASTER_DPI.
	 */
	private static byte[] raster(String imageFormat) throws IOException
	{
		BufferedImage image = new BufferedImage(RASTER_WIDTH, RASTER_HEIGHT, BufferedImage.TYPE_INT_RGB);
		Graphics2D grx = image.createGraphics();
		new FractionalSizeRenderer().render(null, grx, new Rectangle2D.Double(0, 0, RASTER_WIDTH, RASTER_HEIGHT));
		grx.dispose();

		ImageWriter writer = ImageIO.getImageWritersByFormatName(imageFormat).next();
		ImageWriteParam param = writer.getDefaultWriteParam();
		IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
		String formatName = metadata.getNativeMetadataFormatName();
		IIOMetadataNode root = (IIOMetadataNode)metadata.getAsTree(formatName);
		if ("png".equals(imageFormat))
		{
			String pixelsPerMetre = String.valueOf(Math.round(RASTER_DPI / 0.0254));
			IIOMetadataNode pHYs = new IIOMetadataNode("pHYs");
			pHYs.setAttribute("pixelsPerUnitXAxis", pixelsPerMetre);
			pHYs.setAttribute("pixelsPerUnitYAxis", pixelsPerMetre);
			pHYs.setAttribute("unitSpecifier", "meter");
			root.appendChild(pHYs);
		}
		else
		{
			IIOMetadataNode jfif = (IIOMetadataNode)root.getElementsByTagName("app0JFIF").item(0);
			jfif.setAttribute("resUnits", "1");
			jfif.setAttribute("Xdensity", String.valueOf(RASTER_DPI));
			jfif.setAttribute("Ydensity", String.valueOf(RASTER_DPI));
		}
		metadata.setFromTree(formatName, root);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ImageOutputStream imageOut = ImageIO.createImageOutputStream(out))
		{
			writer.setOutput(imageOut);
			writer.write(null, new IIOImage(image, null, metadata), param);
		}
		finally
		{
			writer.dispose();
		}
		return out.toByteArray();
	}

	private Map<String, byte[]> export(
		String format,
		ScaleImageEnum scaleImage,
		int imageDpi,
		Supplier<Renderable> renderers,
		int boxWidth,
		int reportDpi
		) throws JRException
	{
		// report pixels per point
		int scale = reportDpi / JasperPrint.DEFAULT_REPORT_DPI;

		JasperPrint print = new JasperPrint();
		print.setName("OdfClipImage");
		print.setDpi(reportDpi);
		print.setPageWidth(scale * H_ALIGNS.length * V_ALIGNS.length * (boxWidth + 10));
		print.setPageHeight(scale * ROTATIONS.length * (BOX_HEIGHT + 10));

		JRBasePrintPage page = new JRBasePrintPage();
		for (int r = 0; r < ROTATIONS.length; r++)
		{
			for (int c = 0; c < H_ALIGNS.length * V_ALIGNS.length; c++)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(scale * c * (boxWidth + 10));
				image.setY(scale * r * (BOX_HEIGHT + 10));
				image.setWidth(scale * boxWidth);
				image.setHeight(scale * BOX_HEIGHT);
				image.getLineBox().setPadding(scale * PADDING);
				image.setScaleImage(scaleImage);
				image.setRotation(ROTATIONS[r]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderers.get());
				page.addElement(image);
			}
		}
		print.addPage(page);

		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		context.setProperty(Renderable.PROPERTY_IMAGE_DPI, String.valueOf(imageDpi));

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		if ("odt".equals(format))
		{
			JROdtExporter exporter = new JROdtExporter(context);
			exporter.setExporterInput(new SimpleExporterInput(print));
			exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
			exporter.exportReport();
		}
		else
		{
			JROdsExporter exporter = new JROdsExporter(context);
			exporter.setExporterInput(new SimpleExporterInput(print));
			exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
			exporter.exportReport();
		}

		return unzip(out.toByteArray());
	}

	/**
	 * The images in document order, which is the same at any image DPI.
	 */
	private static List<ShownImage> shownImages(Map<String, byte[]> files, double imageDataDpi) throws IOException
	{
		String content = new String(files.get("content.xml"), StandardCharsets.UTF_8);

		// graphic styles may be written to either part
		Map<String, double[]> clips = new HashMap<>();
		for (String part : new String[] {"content.xml", "styles.xml"})
		{
			Matcher style = GRAPHIC_STYLE.matcher(new String(files.get(part), StandardCharsets.UTF_8));
			while (style.find())
			{
				String[] values = style.group(2).split(",");
				double[] clip = new double[values.length];
				for (int i = 0; i < values.length; i++)
				{
					String value = values[i].trim();
					Assert.assertTrue(value.endsWith("in"), "unexpected fo:clip length " + value);
					clip[i] = Double.parseDouble(value.substring(0, value.length() - 2));
				}
				clips.put(style.group(1), clip);
			}
		}

		List<ShownImage> shownImages = new ArrayList<>();
		Matcher frame = IMAGE_FRAME.matcher(content);
		while (frame.find())
		{
			double[] clip = clips.get(frame.group(1));
			Assert.assertNotNull(clip, "no fo:clip in graphic style " + frame.group(1));
			byte[] data = files.get(frame.group(4));
			Assert.assertNotNull(data, "no image file " + frame.group(4));
			BufferedImage raster = ImageIO.read(new ByteArrayInputStream(data));
			Assert.assertNotNull(raster, "unreadable raster " + frame.group(4));

			// all in inches: the frame, the raster at the viewer's resolution, and the fo:clip insets (top, right, bottom, left)
			double frameWidth = Double.parseDouble(frame.group(2));
			double frameHeight = Double.parseDouble(frame.group(3));
			double rasterWidth = raster.getWidth() / imageDataDpi;
			double rasterHeight = raster.getHeight() / imageDataDpi;
			double scaleX = frameWidth / (rasterWidth - clip[3] - clip[1]);
			double scaleY = frameHeight / (rasterHeight - clip[0] - clip[2]);

			ShownImage shown = new ShownImage();
			shown.frameWidth = frameWidth * POINTS_PER_INCH;
			shown.frameHeight = frameHeight * POINTS_PER_INCH;
			shown.left = - clip[3] * scaleX * POINTS_PER_INCH;
			shown.top = - clip[0] * scaleY * POINTS_PER_INCH;
			shown.width = rasterWidth * scaleX * POINTS_PER_INCH;
			shown.height = rasterHeight * scaleY * POINTS_PER_INCH;
			shownImages.add(shown);
		}
		return shownImages;
	}

	private static Map<String, byte[]> unzip(byte[] zip) throws JRException
	{
		Map<String, byte[]> files = new HashMap<>();
		try (ZipInputStream zipIn = new ZipInputStream(new ByteArrayInputStream(zip)))
		{
			ZipEntry entry;
			while ((entry = zipIn.getNextEntry()) != null)
			{
				ByteArrayOutputStream data = new ByteArrayOutputStream();
				byte[] buffer = new byte[8192];
				int read;
				while ((read = zipIn.read(buffer)) > 0)
				{
					data.write(buffer, 0, read);
				}
				files.put(entry.getName(), data.toByteArray());
			}
		}
		catch (IOException e)
		{
			throw new JRException(e);
		}
		return files;
	}

	/**
	 * Checks that an offset is one of the three an alignment gives: none, half the leftover space, or all of it.
	 */
	private static void checkAligned(List<String> errors, String what, double actual, double leftover, double tolerance)
	{
		for (double factor : new double[] {0, 0.5, 1})
		{
			if (Math.abs(actual - factor * leftover) <= tolerance)
			{
				return;
			}
		}
		errors.add(String.format("%s: %.2f, expected 0, %.2f or %.2f", what, actual, leftover / 2, leftover));
	}

	private static void check(List<String> errors, String what, double actual, double expected, double tolerance)
	{
		if (Math.abs(actual - expected) > tolerance)
		{
			errors.add(String.format("%s: %.2f, expected %.2f", what, actual, expected));
		}
	}
}
