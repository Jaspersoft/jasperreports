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
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;
import net.sf.jasperreports.util.Base64Util;

/**
 * Tests that CLIP images exported to HTML are shown at their natural size, at the position
 * given by their alignment, whatever the image DPI and whether images are files or embedded.
 * <p>
 * The checks are on the outcome rather than on a particular markup: the size a browser shows
 * a raster at is the CSS size when one is written, and the raster's own pixel size otherwise,
 * so the test reads the rasters back to find their pixel size.
 * <p>
 * Every image is a CLIP image of 120 x 80 with 4 padding, so 112 x 72 is available to it,
 * and its natural size is the fractional 50.6 x 30.3, so that rounding shows.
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

	// in CSS px; well under the error of rounding to whole pixels, well over float noise
	private static final double TOLERANCE = 0.05;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	private static final Pattern IMG = Pattern.compile("<img [^>]*>");
	private static final Pattern BACKGROUND = Pattern.compile("background-image: url\\('([^']*)'\\)[^\"]*\"");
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

	@DataProvider
	public Object[][] rasterCases()
	{
		return new Object[][] {
			{72, false},
			{72, true},
			{300, false},
			{300, true},
		};
	}

	/**
	 * Unrotated images are written as an absolutely positioned img, rotated ones as a background image
	 * inside a rotated box. Both must show the raster at the natural size; for the img, the position is
	 * also checked, as it is computed by the exporter rather than left to background-position.
	 */
	@Test(dataProvider = "rasterCases")
	public void rasterizedImage(int imageDpi, boolean embedImage) throws Exception
	{
		Map<String, byte[]> files = new HashMap<>();
		String html = export(new FractionalSizeRenderer(), imageDpi, embedImage, files);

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
			double width = cssLength(style, "width", attribute(img, "width"), raster.getWidth());
			double height = cssLength(style, "height", attribute(img, "height"), raster.getHeight());
			check(errors, label + " width", width, NATURAL_WIDTH);
			check(errors, label + " height", height, NATURAL_HEIGHT);
			check(errors, label + " left", cssLength(style, "left", null, 0), ImageUtil.getXAlignFactor(hAlign) * (AVAILABLE_WIDTH - NATURAL_WIDTH));
			check(errors, label + " top", cssLength(style, "top", null, 0), ImageUtil.getYAlignFactor(vAlign) * (AVAILABLE_HEIGHT - NATURAL_HEIGHT));
		}

		// the other three rows are rotated, and their images are all background images
		Matcher background = BACKGROUND.matcher(html);
		int count = 0;
		while (background.find())
		{
			RotationEnum rotation = ROTATIONS[1 + count / (H_ALIGNS.length * V_ALIGNS.length)];
			String label = "rotated " + rotation.getName() + " #" + (count % (H_ALIGNS.length * V_ALIGNS.length));
			count++;

			BufferedImage raster = readRaster(background.group(1), files);
			Matcher size = Pattern.compile("background-size: ([^;\"]*)").matcher(background.group());
			Assert.assertTrue(size.find(), label + " has no background-size");
			String[] values = size.group(1).trim().split("\\s+");
			// background-size: auto (one value or two) is the raster's own size
			double width = cssLength(values[0], raster.getWidth());
			double height = cssLength(values.length > 1 ? values[1] : "auto", raster.getHeight());
			check(errors, label + " width", width, NATURAL_WIDTH);
			check(errors, label + " height", height, NATURAL_HEIGHT);
		}
		Assert.assertEquals(count, (ROTATIONS.length - 1) * H_ALIGNS.length * V_ALIGNS.length, "background images, one per rotated image");

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values at " + imageDpi + " dpi, "
			+ (embedImage ? "embedded" : "as files") + ":\n" + String.join("\n", errors));
	}

	/**
	 * Embedded SVG images are written inline, cropped by a viewBox whose origin is the image's offset
	 * from the box, negated. It is in the SVG's own units, so the image DPI plays no part.
	 */
	@Test
	public void embeddedSvgImage() throws Exception
	{
		String svg =
			"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
			+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + NATURAL_WIDTH + "\" height=\"" + NATURAL_HEIGHT + "\">\n"
			+ "<rect x=\"0\" y=\"0\" width=\"" + NATURAL_WIDTH + "\" height=\"" + NATURAL_HEIGHT + "\" fill=\"black\"/>\n"
			+ "</svg>\n";
		String html = export(SimpleDataRenderer.getInstance(svg.getBytes(StandardCharsets.UTF_8)), 72, true, new HashMap<>());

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

			// alignment applies in the rotated image's frame, which is swapped for a quarter turn
			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
			double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;

			String[] viewBox = viewBoxes.get(i).trim().split("\\s+");
			check(errors, label + " viewBox x", Double.parseDouble(viewBox[0]), ImageUtil.getXAlignFactor(hAlign) * (NATURAL_WIDTH - frameWidth));
			check(errors, label + " viewBox y", Double.parseDouble(viewBox[1]), ImageUtil.getYAlignFactor(vAlign) * (NATURAL_HEIGHT - frameHeight));
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	private String export(Renderable renderer, int imageDpi, boolean embedImage, Map<String, byte[]> files) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("HtmlClipImage");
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
	 * or else the default, as a browser would take it.
	 */
	private static double cssLength(String style, String property, String attribute, double defaultValue)
	{
		if (style != null)
		{
			Matcher matcher = Pattern.compile("(?:^|[;\\s])" + property + "\\s*:\\s*([^;]*)").matcher(style);
			if (matcher.find())
			{
				return cssLength(matcher.group(1).trim(), defaultValue);
			}
		}
		if (attribute != null)
		{
			return Double.parseDouble(attribute);
		}
		return defaultValue;
	}

	private static double cssLength(String value, double autoValue)
	{
		if ("auto".equals(value))
		{
			return autoValue;
		}
		// the default size unit is px, and the report DPI and zoom are the defaults, so a CSS px is a report pixel
		Assert.assertTrue(value.endsWith("px"), "unexpected CSS length " + value);
		return Double.parseDouble(value.substring(0, value.length() - 2));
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

	private static void check(List<String> errors, String what, double actual, double expected)
	{
		if (Math.abs(actual - expected) > TOLERANCE)
		{
			errors.add(String.format("%s: %.2f, expected %.2f", what, actual, expected));
		}
	}
}
