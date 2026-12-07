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

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.testng.Assert;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;
import net.sf.jasperreports.export.SimpleHtmlReportConfiguration;
import net.sf.jasperreports.renderers.SimpleDataRenderer;
import net.sf.jasperreports.util.Base64Util;

/**
 * Tests that rotated images exported to HTML with embedded images are written in a form browsers accept.
 * Rotated images go through the CSS background image path, where a data URL must not contain line breaks
 * and SVG markup cannot be used as a URL at all.
 */
public class HtmlEmbeddedRotatedImageTest
{
	private static final RotationEnum[] ROTATIONS = {RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final ScaleImageEnum[] SCALES = {ScaleImageEnum.RETAIN_SHAPE, ScaleImageEnum.CLIP, ScaleImageEnum.FILL_FRAME};

	private static final String SVG =
		"<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
		+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"40\" height=\"20\" viewBox=\"0 0 40 20\">\n"
		+ "<rect x=\"0\" y=\"0\" width=\"10\" height=\"20\" fill=\"red\"/>\n"
		+ "</svg>\n";

	@Test
	public void singleLineBase64()
	{
		byte[] data = new byte[300];
		new Random(42).nextBytes(data);

		String encoded = Base64Util.encode(data, false);
		Assert.assertFalse(encoded.contains("\n") || encoded.contains("\r"), "single-line output contains a line break");

		try
		{
			Assert.assertTrue(Arrays.equals(data, Base64Util.decode(encoded)), "single-line output does not decode back");
		}
		catch (IOException e)
		{
			throw new RuntimeException(e);
		}

		// the multi-line default is kept
		Assert.assertTrue(Base64Util.encode(data).contains("\n"), "multi-line output has no line break");
	}

	@Test
	public void rotatedRasterImages() throws Exception
	{
		String html = export(SimpleDataRenderer.getInstance(createPng()));

		assertNoLineBreakInStyle(html);
		Assert.assertEquals(count(html, "background-image: url('data:image/png;base64,"), ROTATIONS.length * SCALES.length,
			"rotated PNGs written as background data URLs");
	}

	@Test
	public void rotatedSvgImages() throws Exception
	{
		String html = export(SimpleDataRenderer.getInstance(SVG.getBytes(StandardCharsets.UTF_8)));

		assertNoLineBreakInStyle(html);
		Assert.assertEquals(count(html, "url('&lt;"), 0, "SVG markup written into a CSS url()");
		Assert.assertEquals(count(html, "background-image"), 0, "rotated SVGs written as background images");
		Assert.assertEquals(count(html, "<svg style=\"display: block;\""), ROTATIONS.length * SCALES.length,
			"rotated SVGs written inline");
		Assert.assertEquals(count(html, "preserveAspectRatio=\"xMinYMin meet\""), ROTATIONS.length,
			"RETAIN_SHAPE rotated SVGs aligned top left by default");
		Assert.assertEquals(count(html, "preserveAspectRatio=\"none\""), ROTATIONS.length,
			"FILL_FRAME rotated SVGs stretched");
	}

	private String export(SimpleDataRenderer renderer) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("HtmlEmbeddedRotatedImage");
		print.setPageWidth(400);
		print.setPageHeight(400);

		JRBasePrintPage page = new JRBasePrintPage();
		int y = 0;
		for (RotationEnum rotation : ROTATIONS)
		{
			int x = 0;
			for (ScaleImageEnum scale : SCALES)
			{
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(x);
				image.setY(y);
				image.setWidth(rotation == RotationEnum.UPSIDE_DOWN ? 80 : 40);
				image.setHeight(rotation == RotationEnum.UPSIDE_DOWN ? 40 : 80);
				image.setRotation(rotation);
				image.setScaleImage(scale);
				image.setRenderer(renderer);
				page.addElement(image);
				x += 100;
			}
			y += 100;
		}
		print.addPage(page);

		SimpleHtmlReportConfiguration configuration = new SimpleHtmlReportConfiguration();
		configuration.setEmbedImage(true);

		StringWriter out = new StringWriter();
		HtmlExporter exporter = new HtmlExporter();
		exporter.setExporterInput(new SimpleExporterInput(print));
		exporter.setExporterOutput(new SimpleHtmlExporterOutput(out));
		exporter.setConfiguration(configuration);
		exporter.exportReport();
		return out.toString();
	}

	private static byte[] createPng() throws IOException
	{
		// random pixels, so that the PNG is large enough for its base64 to span several 76 character lines
		BufferedImage image = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
		Random random = new Random(42);
		for (int i = 0; i < image.getWidth(); i++)
		{
			for (int j = 0; j < image.getHeight(); j++)
			{
				image.setRGB(i, j, random.nextInt(0xFFFFFF));
			}
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

	private static void assertNoLineBreakInStyle(String html)
	{
		Matcher matcher = Pattern.compile("style=\"[^\"]*\"").matcher(html);
		while (matcher.find())
		{
			String style = matcher.group();
			Assert.assertFalse(style.contains("\n") || style.contains("\r") || style.contains("&#xA;") || style.contains("&#xD;"),
				"line break in style attribute: " + style.substring(0, Math.min(100, style.length())));
		}
	}

	private static int count(String text, String part)
	{
		int count = 0;
		for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + part.length()))
		{
			count++;
		}
		return count;
	}
}
