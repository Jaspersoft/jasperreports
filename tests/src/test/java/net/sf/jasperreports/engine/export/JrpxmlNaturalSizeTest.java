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
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import javax.imageio.ImageIO;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.engine.xml.JRPrintXmlLoader;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleXmlExporterOutput;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DataRenderable;
import net.sf.jasperreports.renderers.DimensionDataRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.RenderersCache;
import net.sf.jasperreports.renderers.ResourceRenderer;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Tests that images keep their natural size, in 1/72 inch, through a JRPXML export and reload, with the images
 * embedded and in separate files. The pixel count of a rasterized renderer follows the image DPI, so the
 * file states the natural size of every image whose data does not give it.
 * <p>
 * The page holds, in 120 x 78 pt boxes: a renderer with a natural size of 60 x 36 pt, a renderer without a natural
 * size, unrotated and rotated left, raster data that states a natural size of half its pixel count, as fill-time
 * image charts do, and plain raster data, whose natural size is its pixel count.
 */
public class JrpxmlNaturalSizeTest
{
	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 78;

	private static class SizedRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return new SimpleDimension2D(60, 36);
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
		}
	}

	private static class UnsizedRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
		}
	}

	@DataProvider
	public Object[][] configurations()
	{
		return new Object[][] {
			{72, null, true},
			{72, "300", true},
			{144, null, true},
			{144, "144", true},
			{144, "300", true},
			{72, null, false},
			{144, "300", false},
		};
	}

	private static byte[] png(int width, int height) throws Exception
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
		return out.toByteArray();
	}

	@Test(dataProvider = "configurations")
	public void naturalSize(int reportDpi, String imageDpi, boolean embedded) throws Exception
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		if (imageDpi != null)
		{
			context.setProperty(Renderable.PROPERTY_IMAGE_DPI, imageDpi);
		}

		Renderable[] renderers = {
			new SizedRenderer(),
			new UnsizedRenderer(),
			new UnsizedRenderer(),
			new DimensionDataRenderer(png(240, 156), null, 120, 78),
			SimpleDataRenderer.getInstance(png(30, 20)),
		};
		RotationEnum[] rotations = {RotationEnum.NONE, RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.NONE, RotationEnum.NONE};
		double[][] naturalSizes = {{60, 36}, {BOX_WIDTH, BOX_HEIGHT}, {BOX_HEIGHT, BOX_WIDTH}, {120, 78}, {30, 20}};
		
		double scale = reportDpi / 72d;

		JasperPrint print = new JasperPrint();
		print.setName("JrpxmlNaturalSize");
		print.setDpi(reportDpi);
		print.setPageWidth((int)(renderers.length * 130 * scale));
		print.setPageHeight((int)(100 * scale));

		JRBasePrintPage page = new JRBasePrintPage();
		for (int i = 0; i < renderers.length; i++)
		{
			JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
			image.setX((int)(i * 130 * scale));
			image.setWidth((int)(BOX_WIDTH * scale));
			image.setHeight((int)(BOX_HEIGHT * scale));
			image.setScaleImage(ScaleImageEnum.CLIP);
			image.setRotation(rotations[i]);
			image.setRenderer(renderers[i]);
			page.addElement(image);
		}
		print.addPage(page);

		File imagesDir = embedded ? null : Files.createTempDirectory("jrpxml-natural-size").toFile();
		try
		{
			StringWriter xml = new StringWriter();
			SimpleXmlExporterOutput output = new SimpleXmlExporterOutput(xml);
			output.setEmbeddingImages(embedded);
			if (!embedded)
			{
				output.setImageHandler(new FileXmlResourceHandler(imagesDir, imagesDir.getAbsolutePath() + File.separator + "{0}"));
			}
			JRXmlExporter exporter = new JRXmlExporter(context);
			exporter.setExporterInput(new SimpleExporterInput(print));
			exporter.setExporterOutput(output);
			exporter.exportReport();

			JasperPrint loaded = JRPrintXmlLoader.load(context, new ByteArrayInputStream(xml.toString().getBytes(StandardCharsets.UTF_8)));
			List<JRPrintElement> elements = loaded.getPages().get(0).getElements();
			RenderersCache renderersCache = new RenderersCache(context);
			for (int i = 0; i < renderers.length; i++)
			{
				Renderable renderer = ((JRBasePrintImage)elements.get(i)).getRenderer();
				if (renderer instanceof ResourceRenderer)
				{
					renderer = renderersCache.getLoadedRenderer((ResourceRenderer)renderer);
				}
				Dimension2D naturalSize = renderersCache.getDimensionRenderable(renderer).getDimension(context);
				String message = "image " + i + " natural size";
				Assert.assertEquals(naturalSize.getWidth(), naturalSizes[i][0], 0.01, message);
				Assert.assertEquals(naturalSize.getHeight(), naturalSizes[i][1], 0.01, message);

				// the raster has the shape of the natural size, turned for the renderer drawn rotated left
				BufferedImage raster = ImageIO.read(new ByteArrayInputStream(((DataRenderable)renderer).getData(context)));
				Assert.assertEquals((double)raster.getWidth() / raster.getHeight(), naturalSizes[i][0] / naturalSizes[i][1], 0.02, "image " + i + " raster shape");
			}

			// plain raster data, the last image, gives its natural size itself
			Assert.assertEquals(count(xml.toString(), "naturalWidth="), renderers.length - 1, "images written with a natural size");
		}
		finally
		{
			if (imagesDir != null)
			{
				File[] files = imagesDir.listFiles();
				if (files != null)
				{
					for (File file : files)
					{
						file.delete();
					}
				}
				imagesDir.delete();
			}
		}
	}

	private static int count(String text, String part)
	{
		int count = 0;
		for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + 1))
		{
			count++;
		}
		return count;
	}
}
