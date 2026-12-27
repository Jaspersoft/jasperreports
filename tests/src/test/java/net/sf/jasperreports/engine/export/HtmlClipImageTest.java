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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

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
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;
import net.sf.jasperreports.export.SimpleHtmlReportConfiguration;
import net.sf.jasperreports.export.type.HtmlSizeUnitEnum;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;
import net.sf.jasperreports.util.Base64Util;

/**
 * Tests that CLIP images exported to HTML are shown at their natural size, at the position
 * given by their alignment, whatever the image DPI and whether images are files or embedded.
 * Like the cells around them, they must also follow the zoom ratio, the report DPI and the
 * HTML size unit.
 * <p>
 * The checks are on the outcome rather than on a particular markup: the size a browser shows
 * a raster at is the CSS size when one is written, and the raster's own pixel size otherwise,
 * so the test reads the rasters back to find their pixel size. Every length is converted to
 * the CSS px a browser shows it at, then to report pixels, so the expected values are the same
 * for every zoom ratio and size unit.
 * <p>
 * A natural size is in 1/72 inch whatever the report DPI, as in the PDF and Graphics2D exporters,
 * so in report pixels it is the natural size times the report DPI over 72.
 * <p>
 * Every image is a CLIP image of 120 x 80 with 4 padding, so 112 x 72 is available to it,
 * and its natural size is the fractional 50.6 x 30.3, so that rounding shows, or it has none.
 */
public class HtmlClipImageTest
{
	private static final double NATURAL_WIDTH = 50.6;
	private static final double NATURAL_HEIGHT = 30.3;

	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;
	private static final int AVAILABLE_WIDTH = BOX_WIDTH - 2 * PADDING;
	private static final int AVAILABLE_HEIGHT = BOX_HEIGHT - 2 * PADDING;

	// in report pixels; well under the error of rounding to whole pixels, well over float noise
	private static final double TOLERANCE = 0.05;

	// CSS px per CSS pt
	private static final double PX_PER_PT = 96.0 / 72.0;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	private static final Pattern IMG = Pattern.compile("<img [^>]*>");
	// the rotated box, then the background image inside it
	private static final Pattern BACKGROUND = Pattern.compile(
		"<div style=\"width: ([^;]*); height: ([^;]*); position: absolute; overflow: hidden; left: ([^;]*);top: ([^;]*); [^\"]*\">"
		+ "<div style=\"[^\"]*background-image: url\\('([^']*)'\\)[^\"]*\"");
	private static final Pattern SVG_VIEW_BOX = Pattern.compile("<svg [^>]*viewBox=\"([^\"]*)\"");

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
	 * The same drawing with no natural size, a Graphics2DRenderable that is not a DimensionRenderable, as the charts renderer is.
	 */
	private static class NoNaturalSizeRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
			grx.setColor(Color.RED);
			grx.fill(new Rectangle2D.Double(rectangle.getX(), rectangle.getY(), rectangle.getWidth() / 4, rectangle.getHeight() / 4));
		}
	}

	@DataProvider
	public Object[][] rasterCases()
	{
		return new Object[][] {
			// image DPI, embedded, zoom ratio, size unit, report DPI
			{72, false, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{72, true, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{300, false, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{300, true, 1f, HtmlSizeUnitEnum.PIXEL, 72},
			{72, false, 2f, HtmlSizeUnitEnum.PIXEL, 72},
			{300, true, 2f, HtmlSizeUnitEnum.PIXEL, 72},
			{72, false, 1f, HtmlSizeUnitEnum.POINT, 72},
			{300, true, 1f, HtmlSizeUnitEnum.POINT, 72},
			{72, false, 1f, HtmlSizeUnitEnum.PIXEL, 144},
			{300, true, 1f, HtmlSizeUnitEnum.PIXEL, 144},
			{300, false, 1.5f, HtmlSizeUnitEnum.POINT, 96},
		};
	}

	/**
	 * Unrotated images are written as an absolutely positioned img, rotated ones as a background image
	 * inside a rotated box. Both must show the raster at the natural size; for the img, the position is
	 * also checked, as it is computed by the exporter rather than left to background-position, and so is
	 * the rotated box, whose size and offset the exporter computes too.
	 */
	@Test(dataProvider = "rasterCases")
	public void rasterizedImage(int imageDpi, boolean embedImage, float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws Exception
	{
		// the natural size in report pixels
		checkRasterizedImages(new FractionalSizeRenderer(), NATURAL_WIDTH * reportDpi / 72.0, NATURAL_HEIGHT * reportDpi / 72.0,
			false, imageDpi, embedImage, zoomRatio, sizeUnit, reportDpi);
	}

	/**
	 * A renderer with no natural size is drawn at the available area, so it must be shown at that size, whatever
	 * the image DPI, and its raster must have that shape. As in the other exporters, and in the other scale modes,
	 * the area is swapped for a quarter turn, so that the turned drawing fills the box.
	 */
	@Test(dataProvider = "rasterCases")
	public void rasterizedImageWithoutNaturalSize(int imageDpi, boolean embedImage, float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws Exception
	{
		checkRasterizedImages(new NoNaturalSizeRenderer(), AVAILABLE_WIDTH, AVAILABLE_HEIGHT,
			true, imageDpi, embedImage, zoomRatio, sizeUnit, reportDpi);
	}

	/**
	 * @param naturalWidth the width every image must be shown at, in report pixels
	 * @param naturalHeight the height every image must be shown at, in report pixels
	 * @param drawnAtShownSize whether the raster must also have the shown size's shape, as the exporter drew it at that size;
	 * such an image is drawn at the available area, so for a quarter turn, its width and height are swapped
	 */
	private void checkRasterizedImages(Renderable renderer, double naturalWidth, double naturalHeight, boolean drawnAtShownSize,
		int imageDpi, boolean embedImage, float zoomRatio, HtmlSizeUnitEnum sizeUnit, int reportDpi) throws Exception
	{
		Map<String, byte[]> files = new HashMap<>();
		String html = export(renderer, imageDpi, embedImage, zoomRatio, sizeUnit, reportDpi, files);

		// the CSS px a browser shows one report pixel at: the exporter writes a length of n report pixels
		// as n * zoomRatio * 72 / reportDpi, followed by the size unit
		double scale = zoomRatio * 72.0 / reportDpi * (sizeUnit == HtmlSizeUnitEnum.POINT ? PX_PER_PT : 1);

		List<String> errors = new ArrayList<>();

		// the HTML table lists the elements row by row, and each row of the page is one rotation;
		// the first row is unrotated, and its images are all img elements
		List<String> imgs = findAll(IMG, html, 0);
		Assert.assertEquals(imgs.size(), H_ALIGNS.length * V_ALIGNS.length, "img elements, one per unrotated image");
		for (int i = 0; i < imgs.size(); i++)
		{
			String img = imgs.get(i);
			HorizontalImageAlignEnum hAlign = H_ALIGNS[i / V_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[i % V_ALIGNS.length];
			String label = "unrotated " + hAlign.getName() + "/" + vAlign.getName();

			BufferedImage raster = readRaster(attribute(img, "src"), files);
			String style = attribute(img, "style");
			double width = cssLength(style, "width", attribute(img, "width"), raster.getWidth(), scale);
			double height = cssLength(style, "height", attribute(img, "height"), raster.getHeight(), scale);
			check(errors, label + " width", width, naturalWidth);
			check(errors, label + " height", height, naturalHeight);
			check(errors, label + " left", cssLength(style, "left", null, 0, scale), ImageUtil.getXAlignFactor(hAlign) * (AVAILABLE_WIDTH - naturalWidth));
			check(errors, label + " top", cssLength(style, "top", null, 0, scale), ImageUtil.getYAlignFactor(vAlign) * (AVAILABLE_HEIGHT - naturalHeight));
			if (drawnAtShownSize)
			{
				checkRasterShape(errors, label, raster, naturalWidth, naturalHeight);
			}
		}

		// the other three rows are rotated, and their images are all background images
		Matcher background = BACKGROUND.matcher(html);
		int count = 0;
		while (background.find())
		{
			RotationEnum rotation = ROTATIONS[1 + count / (H_ALIGNS.length * V_ALIGNS.length)];
			String label = "rotated " + rotation.getName() + " #" + (count % (H_ALIGNS.length * V_ALIGNS.length));
			count++;

			// the box is the available area turned with the image, so it is swapped for a quarter turn,
			// and shifted so that it turns about the available area's centre
			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			check(errors, label + " box width", cssLength(background.group(1), 0, scale), swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH);
			check(errors, label + " box height", cssLength(background.group(2), 0, scale), swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT);
			check(errors, label + " box left", cssLength(background.group(3), 0, scale), swapped ? (AVAILABLE_WIDTH - AVAILABLE_HEIGHT) / 2.0 : 0);
			check(errors, label + " box top", cssLength(background.group(4), 0, scale), swapped ? (AVAILABLE_HEIGHT - AVAILABLE_WIDTH) / 2.0 : 0);

			double shownWidth = drawnAtShownSize && swapped ? naturalHeight : naturalWidth;
			double shownHeight = drawnAtShownSize && swapped ? naturalWidth : naturalHeight;

			BufferedImage raster = readRaster(background.group(5), files);
			Matcher size = Pattern.compile("background-size: ([^;\"]*)").matcher(background.group());
			Assert.assertTrue(size.find(), label + " has no background-size");
			String[] values = size.group(1).trim().split("\\s+");
			// background-size: auto (one value or two) is the raster's own size
			double width = cssLength(values[0], raster.getWidth(), scale);
			double height = cssLength(values.length > 1 ? values[1] : "auto", raster.getHeight(), scale);
			check(errors, label + " width", width, shownWidth);
			check(errors, label + " height", height, shownHeight);
			if (drawnAtShownSize)
			{
				checkRasterShape(errors, label, raster, shownWidth, shownHeight);
			}
		}
		Assert.assertEquals(count, (ROTATIONS.length - 1) * H_ALIGNS.length * V_ALIGNS.length, "background images, one per rotated image");

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values at " + imageDpi + " dpi, "
			+ (embedImage ? "embedded" : "as files") + ", zoom " + zoomRatio + ", " + sizeUnit.getName()
			+ ", report DPI " + reportDpi + ":\n" + String.join("\n", errors));
	}

	@DataProvider
	public Object[][] svgCases()
	{
		return new Object[][] {
			{72},
			{144},
		};
	}

	/**
	 * Embedded SVG images are written inline, cropped by a viewBox whose origin is the image's offset
	 * from the box, negated. It is in the SVG's own units, those of its natural size, so the image DPI
	 * plays no part, and the box is converted to them from report pixels.
	 */
	@Test(dataProvider = "svgCases")
	public void embeddedSvgImage(int reportDpi) throws Exception
	{
		String svg =
			"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
			+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + NATURAL_WIDTH + "\" height=\"" + NATURAL_HEIGHT + "\">\n"
			+ "<rect x=\"0\" y=\"0\" width=\"" + NATURAL_WIDTH + "\" height=\"" + NATURAL_HEIGHT + "\" fill=\"black\"/>\n"
			+ "</svg>\n";
		String html = export(SimpleDataRenderer.getInstance(svg.getBytes(StandardCharsets.UTF_8)), 72, true, 1f, HtmlSizeUnitEnum.PIXEL, reportDpi, new HashMap<>());

		List<String> errors = new ArrayList<>();

		// the test SVG has no viewBox of its own, so every viewBox is one written by the exporter
		List<String> viewBoxes = findAll(SVG_VIEW_BOX, html, 1);
		Assert.assertEquals(viewBoxes.size(), ROTATIONS.length * H_ALIGNS.length * V_ALIGNS.length, "inline SVGs, one per image");
		for (int i = 0; i < viewBoxes.size(); i++)
		{
			RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
			HorizontalImageAlignEnum hAlign = H_ALIGNS[(i / V_ALIGNS.length) % H_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[i % V_ALIGNS.length];
			String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

			// alignment applies in the rotated image's frame, which is swapped for a quarter turn;
			// the frame in the SVG's units
			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			double frameWidth = (swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH) * 72.0 / reportDpi;
			double frameHeight = (swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT) * 72.0 / reportDpi;

			String[] viewBox = viewBoxes.get(i).trim().split("\\s+");
			check(errors, label + " viewBox x", Double.parseDouble(viewBox[0]), ImageUtil.getXAlignFactor(hAlign) * (NATURAL_WIDTH - frameWidth));
			check(errors, label + " viewBox y", Double.parseDouble(viewBox[1]), ImageUtil.getYAlignFactor(vAlign) * (NATURAL_HEIGHT - frameHeight));
			check(errors, label + " viewBox width", Double.parseDouble(viewBox[2]), frameWidth);
			check(errors, label + " viewBox height", Double.parseDouble(viewBox[3]), frameHeight);
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values at report DPI " + reportDpi + ":\n" + String.join("\n", errors));
	}

	private String export(
		Renderable renderer,
		int imageDpi,
		boolean embedImage,
		float zoomRatio,
		HtmlSizeUnitEnum sizeUnit,
		int reportDpi,
		Map<String, byte[]> files
		) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("HtmlClipImage");
		print.setDpi(reportDpi);
		print.setPageWidth(H_ALIGNS.length * V_ALIGNS.length * (BOX_WIDTH + 10));
		print.setPageHeight(ROTATIONS.length * (BOX_HEIGHT + 10));

		JRBasePrintPage page = new JRBasePrintPage();
		for (int r = 0; r < ROTATIONS.length; r++)
		{
			for (int c = 0; c < H_ALIGNS.length * V_ALIGNS.length; c++)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(c * (BOX_WIDTH + 10));
				image.setY(r * (BOX_HEIGHT + 10));
				image.setWidth(BOX_WIDTH);
				image.setHeight(BOX_HEIGHT);
				image.getLineBox().setPadding(PADDING);
				image.setScaleImage(ScaleImageEnum.CLIP);
				image.setRotation(ROTATIONS[r]);
				image.setHorizontalImageAlign(H_ALIGNS[c / V_ALIGNS.length]);
				image.setVerticalImageAlign(V_ALIGNS[c % V_ALIGNS.length]);
				image.setRenderer(renderer);
				page.addElement(image);
			}
		}
		print.addPage(page);

		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		context.setProperty(Renderable.PROPERTY_IMAGE_DPI, String.valueOf(imageDpi));

		SimpleHtmlReportConfiguration configuration = new SimpleHtmlReportConfiguration();
		configuration.setEmbedImage(embedImage);
		configuration.setZoomRatio(zoomRatio);
		configuration.setSizeUnit(sizeUnit);

		StringWriter out = new StringWriter();
		SimpleHtmlExporterOutput output = new SimpleHtmlExporterOutput(out);
		output.setImageHandler(new HtmlResourceHandler()
		{
			@Override
			public String getResourcePath(String id)
			{
				return id;
			}

			@Override
			public void handleResource(String id, byte[] data)
			{
				files.put(id, data);
			}
		});

		HtmlExporter exporter = new HtmlExporter(context);
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(output);
		exporter.setConfiguration(configuration);
		exporter.exportReport();
		return out.toString();
	}

	private static BufferedImage readRaster(String source, Map<String, byte[]> files) throws IOException
	{
		byte[] data;
		String dataUrlPrefix = "data:image/png;base64,";
		if (source.startsWith(dataUrlPrefix))
		{
			data = Base64Util.decode(source.substring(dataUrlPrefix.length()));
		}
		else
		{
			data = files.get(source);
			Assert.assertNotNull(data, "no image file " + source);
		}
		BufferedImage raster = ImageIO.read(new ByteArrayInputStream(data));
		Assert.assertNotNull(raster, "unreadable raster " + source);
		return raster;
	}

	/**
	 * The value of a property in a style attribute, or else of an HTML attribute (a number of CSS px),
	 * or else the default (in CSS px), as a browser would take it, in report pixels.
	 *
	 * @param scale the CSS px a browser shows one report pixel at
	 */
	private static double cssLength(String style, String property, String attribute, double defaultValue, double scale)
	{
		if (style != null)
		{
			Matcher matcher = Pattern.compile("(?:^|[;\\s])" + property + "\\s*:\\s*([^;]*)").matcher(style);
			if (matcher.find())
			{
				return cssLength(matcher.group(1).trim(), defaultValue, scale);
			}
		}
		if (attribute != null)
		{
			return Double.parseDouble(attribute) / scale;
		}
		return defaultValue / scale;
	}

	/**
	 * A CSS length, or else for auto the given value (in CSS px), in report pixels.
	 *
	 * @param scale the CSS px a browser shows one report pixel at
	 */
	private static double cssLength(String value, double autoValue, double scale)
	{
		double px;
		if ("auto".equals(value))
		{
			px = autoValue;
		}
		else if (value.endsWith("px"))
		{
			px = Double.parseDouble(value.substring(0, value.length() - 2));
		}
		else if (value.endsWith("pt"))
		{
			px = Double.parseDouble(value.substring(0, value.length() - 2)) * PX_PER_PT;
		}
		else
		{
			Assert.fail("unexpected CSS length " + value);
			return 0;
		}
		return px / scale;
	}

	private static String attribute(String tag, String name)
	{
		Matcher matcher = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
		return matcher.find() ? matcher.group(1) : null;
	}

	private static List<String> findAll(Pattern pattern, String text, int group)
	{
		List<String> found = new ArrayList<>();
		Matcher matcher = pattern.matcher(text);
		while (matcher.find())
		{
			found.add(matcher.group(group));
		}
		return found;
	}

	/**
	 * Checks that a raster was drawn at the shape of the given size, give or take the rounding to whole pixels,
	 * so that showing it at that size does not distort the drawing. Its pixel count depends on the resolution
	 * the renderer is rasterized at, which is not what is checked here.
	 */
	private static void checkRasterShape(List<String> errors, String label, BufferedImage raster, double width, double height)
	{
		double expectedWidth = raster.getHeight() * width / height;
		if (Math.abs(raster.getWidth() - expectedWidth) > 1.5)
		{
			errors.add(String.format("%s raster: %dx%d pixels, not the shape of %.2fx%.2f", label, raster.getWidth(), raster.getHeight(), width, height));
		}
	}

	private static void check(List<String> errors, String what, double actual, double expected)
	{
		if (Math.abs(actual - expected) > TOLERANCE)
		{
			errors.add(String.format("%s: %.2f, expected %.2f", what, actual, expected));
		}
	}
}
