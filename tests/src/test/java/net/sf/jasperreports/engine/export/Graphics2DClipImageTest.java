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
import java.awt.geom.AffineTransform;
import java.awt.geom.Dimension2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import javax.imageio.ImageIO;

import org.testng.Assert;
import org.testng.SkipException;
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
import net.sf.jasperreports.engine.util.ExifOrientationEnum;
import net.sf.jasperreports.engine.util.ImageUtil;
import net.sf.jasperreports.engine.util.JRLoader;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleGraphics2DExporterOutput;
import net.sf.jasperreports.export.SimpleGraphics2DReportConfiguration;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * Tests that CLIP and RETAIN_SHAPE images drawn by the Graphics2D exporter get the fractional
 * size and position their natural size and alignment call for, rather than whole points.
 * <p>
 * The renderer records the rectangle it is asked to draw into and the transform in force,
 * so the test checks where the rectangle's top-left and bottom-right corners land on the page:
 * this covers the size, the position and the orientation at once.
 * <p>
 * Every image is 120 x 80 with 4 padding, so 112 x 72 is available to it,
 * and its natural size is the fractional 50.6 x 30.3, so that rounding shows.
 */
public class Graphics2DClipImageTest
{
	private static final double NATURAL_WIDTH = 50.6;
	private static final double NATURAL_HEIGHT = 30.3;

	private static final int BOX_WIDTH = 120;
	private static final int BOX_HEIGHT = 80;
	private static final int PADDING = 4;
	private static final int AVAILABLE_WIDTH = BOX_WIDTH - 2 * PADDING;
	private static final int AVAILABLE_HEIGHT = BOX_HEIGHT - 2 * PADDING;
	private static final int GAP = 10;

	// in points; well under the error of rounding to whole points, well over float noise
	private static final double TOLERANCE = 0.01;

	private static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	private static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	private static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};

	/**
	 * Records each rectangle it is asked to draw into, with the transform in force.
	 */
	private static class RecordingRenderer implements Renderable, Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		private final List<Rectangle2D> rectangles = new ArrayList<>();
		private final List<AffineTransform> transforms = new ArrayList<>();

		@Override
		public String getId()
		{
			return "recording";
		}

		@Override
		public Dimension2D getDimension(JasperReportsContext jasperReportsContext)
		{
			return new SimpleDimension2D(NATURAL_WIDTH, NATURAL_HEIGHT);
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			rectangles.add((Rectangle2D)rectangle.clone());
			transforms.add(grx.getTransform());
		}
	}

	@DataProvider
	public Object[][] scaleImages()
	{
		return new Object[][] {
			{ScaleImageEnum.CLIP},
			{ScaleImageEnum.RETAIN_SHAPE},
		};
	}

	@Test(dataProvider = "scaleImages")
	public void sizeAndPosition(ScaleImageEnum scaleImage) throws Exception
	{
		RecordingRenderer renderer = new RecordingRenderer();
		export(renderer, scaleImage);

		int count = ROTATIONS.length * H_ALIGNS.length * V_ALIGNS.length;
		Assert.assertEquals(renderer.rectangles.size(), count, "render calls, one per image");

		List<String> errors = new ArrayList<>();
		for (int i = 0; i < count; i++)
		{
			RotationEnum rotation = ROTATIONS[i / (H_ALIGNS.length * V_ALIGNS.length)];
			int column = i % (H_ALIGNS.length * V_ALIGNS.length);
			HorizontalImageAlignEnum hAlign = H_ALIGNS[column / V_ALIGNS.length];
			VerticalImageAlignEnum vAlign = V_ALIGNS[column % V_ALIGNS.length];
			String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

			// alignment applies in the rotated image's frame, which is swapped for a quarter turn
			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
			double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;

			double ratio = scaleImage == ScaleImageEnum.CLIP
				? 1
				: Math.min(frameWidth / NATURAL_WIDTH, frameHeight / NATURAL_HEIGHT);
			double width = NATURAL_WIDTH * ratio;
			double height = NATURAL_HEIGHT * ratio;
			double offsetX = ImageUtil.getXAlignFactor(hAlign) * (frameWidth - width);
			double offsetY = ImageUtil.getYAlignFactor(vAlign) * (frameHeight - height);

			Rectangle2D rectangle = renderer.rectangles.get(i);
			AffineTransform transform = renderer.transforms.get(i);
			check(errors, label + " width", rectangle.getWidth(), width);
			check(errors, label + " height", rectangle.getHeight(), height);

			double boxX = column * (BOX_WIDTH + GAP) + PADDING;
			double boxY = (i / (H_ALIGNS.length * V_ALIGNS.length)) * (BOX_HEIGHT + GAP) + PADDING;

			Point2D topLeft = transform.transform(new Point2D.Double(rectangle.getMinX(), rectangle.getMinY()), null);
			Point2D expectedTopLeft = frameToPage(rotation, offsetX, offsetY, boxX, boxY);
			check(errors, label + " top-left x", topLeft.getX(), expectedTopLeft.getX());
			check(errors, label + " top-left y", topLeft.getY(), expectedTopLeft.getY());

			Point2D bottomRight = transform.transform(new Point2D.Double(rectangle.getMaxX(), rectangle.getMaxY()), null);
			Point2D expectedBottomRight = frameToPage(rotation, offsetX + width, offsetY + height, boxX, boxY);
			check(errors, label + " bottom-right x", bottomRight.getX(), expectedBottomRight.getX());
			check(errors, label + " bottom-right y", bottomRight.getY(), expectedBottomRight.getY());
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values for " + scaleImage.getName() + ":\n" + String.join("\n", errors));
	}

	/**
	 * Raster images are drawn by a wrapping renderer, which must draw them at the fractional size
	 * it is given too. A raster's natural size is its pixel size, so it only becomes fractional
	 * when scaled, as with RETAIN_SHAPE: a 41 x 19 raster in 112 x 72 is shown at 112 x 51.9.
	 * <p>
	 * Each image is exported on a page of its own at 20x zoom, and the dark pixels are measured;
	 * images are drawn without antialiasing, so each edge is found to within half a device pixel.
	 */
	@Test
	public void rasterImageRetainShape() throws Exception
	{
		int rasterWidth = 41;
		int rasterHeight = 19;
		BufferedImage raster = new BufferedImage(rasterWidth, rasterHeight, BufferedImage.TYPE_INT_RGB);
		// TYPE_INT_RGB starts black, which is the whole image
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(raster, "png", png);
		Renderable renderer = SimpleDataRenderer.getInstance(png.toByteArray());

		int zoom = 20;
		List<String> errors = new ArrayList<>();
		for (RotationEnum rotation : ROTATIONS)
		{
			for (HorizontalImageAlignEnum hAlign : H_ALIGNS)
			{
				for (VerticalImageAlignEnum vAlign : V_ALIGNS)
				{
					String label = rotation.getName() + " " + hAlign.getName() + "/" + vAlign.getName();

					boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
					double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
					double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;
					double ratio = Math.min(frameWidth / rasterWidth, frameHeight / rasterHeight);
					double width = rasterWidth * ratio;
					double height = rasterHeight * ratio;
					double offsetX = ImageUtil.getXAlignFactor(hAlign) * (frameWidth - width);
					double offsetY = ImageUtil.getYAlignFactor(vAlign) * (frameHeight - height);

					Point2D corner1 = frameToPage(rotation, offsetX, offsetY, PADDING, PADDING);
					Point2D corner2 = frameToPage(rotation, offsetX + width, offsetY + height, PADDING, PADDING);

					BufferedImage page = exportSingle(renderer, ScaleImageEnum.RETAIN_SHAPE, rotation, hAlign, vAlign, zoom);
					Rectangle2D dark = bounds(page, zoom, Graphics2DClipImageTest::isDark);
					Assert.assertNotNull(dark, label + " drew nothing");

					double halfPixel = 0.5 / zoom;
					checkWithin(errors, label + " left", dark.getMinX(), Math.min(corner1.getX(), corner2.getX()), halfPixel);
					checkWithin(errors, label + " top", dark.getMinY(), Math.min(corner1.getY(), corner2.getY()), halfPixel);
					checkWithin(errors, label + " right", dark.getMaxX(), Math.max(corner1.getX(), corner2.getX()), halfPixel);
					checkWithin(errors, label + " bottom", dark.getMaxY(), Math.max(corner1.getY(), corner2.getY()), halfPixel);
				}
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	/**
	 * JPEGs whose EXIF orientation asks for a rotation are shown upright: ImageDrawer swaps their
	 * natural size for a quarter turn, and the wrapping renderer turns the stored pixels around.
	 * <p>
	 * The four fixtures show the same 19 x 41 picture, black with a red top-left corner, stored
	 * transposed as their EXIF orientation (1, 3, 6 or 8) says. Each is drawn with RETAIN_SHAPE,
	 * aligned top-left, at every element rotation, and must cover the same area of the page,
	 * 33.37 x 72 in the rotated frame, with the red corner where the frame's top-left corner lands.
	 */
	@Test
	public void exifOrientedRasterImage() throws Exception
	{
		int[] orientations = {1, 3, 6, 8};
		byte[][] data = new byte[orientations.length][];
		for (int i = 0; i < orientations.length; i++)
		{
			try (InputStream input = getClass().getResourceAsStream("exif-orientation-" + orientations[i] + ".jpg"))
			{
				Assert.assertNotNull(input, "missing fixture for EXIF orientation " + orientations[i]);
				data[i] = JRLoader.readBytes(input);
			}
		}
		if (ImageUtil.getExifOrientation(data[2]) == ExifOrientationEnum.NORMAL)
		{
			// EXIF orientation is only read when metadata-extractor is on the classpath
			throw new SkipException("EXIF orientation is not read");
		}

		int shownWidth = 19;
		int shownHeight = 41;
		int zoom = 20;
		double halfPixel = 0.5 / zoom;
		List<String> errors = new ArrayList<>();
		for (int i = 0; i < orientations.length; i++)
		{
			Renderable renderer = SimpleDataRenderer.getInstance(data[i]);
			for (RotationEnum rotation : ROTATIONS)
			{
				String label = "EXIF " + orientations[i] + " " + rotation.getName();

				boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
				double frameWidth = swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
				double frameHeight = swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;
				double ratio = Math.min(frameWidth / shownWidth, frameHeight / shownHeight);

				// aligned top-left in the frame, so the picture's top-left corner is the frame's
				Point2D topLeft = frameToPage(rotation, 0, 0, PADDING, PADDING);
				Point2D bottomRight = frameToPage(rotation, shownWidth * ratio, shownHeight * ratio, PADDING, PADDING);

				BufferedImage page = exportSingle(renderer, ScaleImageEnum.RETAIN_SHAPE, rotation,
					HorizontalImageAlignEnum.LEFT, VerticalImageAlignEnum.TOP, zoom);

				Rectangle2D dark = bounds(page, zoom, Graphics2DClipImageTest::isDark);
				Assert.assertNotNull(dark, label + " drew nothing");
				checkWithin(errors, label + " left", dark.getMinX(), Math.min(topLeft.getX(), bottomRight.getX()), halfPixel);
				checkWithin(errors, label + " top", dark.getMinY(), Math.min(topLeft.getY(), bottomRight.getY()), halfPixel);
				checkWithin(errors, label + " right", dark.getMaxX(), Math.max(topLeft.getX(), bottomRight.getX()), halfPixel);
				checkWithin(errors, label + " bottom", dark.getMaxY(), Math.max(topLeft.getY(), bottomRight.getY()), halfPixel);

				// the red corner must sit at the picture's top-left corner, wherever the rotation put it
				Rectangle2D red = bounds(page, zoom, Graphics2DClipImageTest::isRed);
				Assert.assertNotNull(red, label + " drew no red corner");
				double redX = topLeft.getX() <= bottomRight.getX() ? red.getMinX() : red.getMaxX();
				double redY = topLeft.getY() <= bottomRight.getY() ? red.getMinY() : red.getMaxY();
				checkWithin(errors, label + " red corner x", redX, topLeft.getX(), halfPixel);
				checkWithin(errors, label + " red corner y", redY, topLeft.getY(), halfPixel);
			}
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	/**
	 * Draws the test symbol, a black rectangle with a red square in its top-left corner, into the rectangle it is given,
	 * and records that rectangle. It has no natural size, like a draw-type chart.
	 */
	private static class SymbolRenderer implements Renderable, Graphics2DRenderable
	{
		private static final long serialVersionUID = 1L;

		private static final double RED_SIZE = 9;

		private final List<Rectangle2D> rectangles = new ArrayList<>();

		@Override
		public String getId()
		{
			return "symbol";
		}

		@Override
		public void render(JasperReportsContext jasperReportsContext, Graphics2D grx, Rectangle2D rectangle)
		{
			rectangles.add((Rectangle2D)rectangle.clone());
			grx.setColor(Color.BLACK);
			grx.fill(rectangle);
			grx.setColor(Color.RED);
			grx.fill(new Rectangle2D.Double(rectangle.getX(), rectangle.getY(), RED_SIZE, RED_SIZE));
		}
	}

	@DataProvider
	public Object[][] allScaleImages()
	{
		return new Object[][] {
			{ScaleImageEnum.CLIP},
			{ScaleImageEnum.RETAIN_SHAPE},
			{ScaleImageEnum.FILL_FRAME},
		};
	}

	/**
	 * A renderer without a natural size is drawn at the size it is shown, the available area, turned with the image:
	 * for a quarter turn it gets the swapped area, so that the turned drawing fills the box in every scale mode,
	 * with the red square at the corner the rotation puts the top-left corner of the drawing.
	 */
	@Test(dataProvider = "allScaleImages")
	public void rendererWithoutNaturalSize(ScaleImageEnum scaleImage) throws Exception
	{
		int zoom = 4;
		double halfPixel = 0.5 / zoom;
		List<String> errors = new ArrayList<>();
		for (RotationEnum rotation : ROTATIONS)
		{
			String label = scaleImage.getName() + " " + rotation.getName();

			SymbolRenderer renderer = new SymbolRenderer();
			BufferedImage page = exportSingle(renderer, scaleImage, rotation,
				HorizontalImageAlignEnum.LEFT, VerticalImageAlignEnum.TOP, zoom);

			boolean swapped = rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
			Assert.assertEquals(renderer.rectangles.size(), 1, label + " render calls");
			Rectangle2D rectangle = renderer.rectangles.get(0);
			check(errors, label + " rendered width", rectangle.getWidth(), swapped ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH);
			check(errors, label + " rendered height", rectangle.getHeight(), swapped ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT);

			Rectangle2D dark = bounds(page, zoom, Graphics2DClipImageTest::isDark);
			Assert.assertNotNull(dark, label + " drew nothing");
			checkWithin(errors, label + " left", dark.getMinX(), PADDING, halfPixel);
			checkWithin(errors, label + " top", dark.getMinY(), PADDING, halfPixel);
			checkWithin(errors, label + " right", dark.getMaxX(), PADDING + AVAILABLE_WIDTH, halfPixel);
			checkWithin(errors, label + " bottom", dark.getMaxY(), PADDING + AVAILABLE_HEIGHT, halfPixel);

			Point2D topLeft = frameToPage(rotation, 0, 0, PADDING, PADDING);
			Point2D redCorner = frameToPage(rotation, SymbolRenderer.RED_SIZE, SymbolRenderer.RED_SIZE, PADDING, PADDING);
			Rectangle2D red = bounds(page, zoom, Graphics2DClipImageTest::isRed);
			Assert.assertNotNull(red, label + " drew no red square");
			checkWithin(errors, label + " red left", red.getMinX(), Math.min(topLeft.getX(), redCorner.getX()), halfPixel);
			checkWithin(errors, label + " red top", red.getMinY(), Math.min(topLeft.getY(), redCorner.getY()), halfPixel);
			checkWithin(errors, label + " red right", red.getMaxX(), Math.max(topLeft.getX(), redCorner.getX()), halfPixel);
			checkWithin(errors, label + " red bottom", red.getMaxY(), Math.max(topLeft.getY(), redCorner.getY()), halfPixel);
		}

		Assert.assertTrue(errors.isEmpty(), errors.size() + " wrong values:\n" + String.join("\n", errors));
	}

	private BufferedImage exportSingle(
		Renderable renderer,
		ScaleImageEnum scaleImage,
		RotationEnum rotation,
		HorizontalImageAlignEnum hAlign,
		VerticalImageAlignEnum vAlign,
		int zoom
		) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("Graphics2DClipImage");
		print.setPageWidth(BOX_WIDTH);
		print.setPageHeight(BOX_HEIGHT);

		JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
		image.setWidth(BOX_WIDTH);
		image.setHeight(BOX_HEIGHT);
		image.getLineBox().setPadding(PADDING);
		image.setScaleImage(scaleImage);
		image.setRotation(rotation);
		image.setHorizontalImageAlign(hAlign);
		image.setVerticalImageAlign(vAlign);
		image.setRenderer(renderer);

		JRBasePrintPage page = new JRBasePrintPage();
		page.addElement(image);
		print.addPage(page);

		BufferedImage canvas = new BufferedImage(BOX_WIDTH * zoom, BOX_HEIGHT * zoom, BufferedImage.TYPE_INT_RGB);
		Graphics2D grx = canvas.createGraphics();
		try
		{
			grx.setColor(Color.WHITE);
			grx.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());

			SimpleGraphics2DExporterOutput output = new SimpleGraphics2DExporterOutput();
			output.setGraphics2D(grx);

			SimpleGraphics2DReportConfiguration configuration = new SimpleGraphics2DReportConfiguration();
			configuration.setZoomRatio((float)zoom);

			JRGraphics2DExporter exporter = new JRGraphics2DExporter(new SimpleJasperReportsContext());
			exporter.setExporterInput(new SimpleExporterInput(print));
			exporter.setExporterOutput(output);
			exporter.setConfiguration(configuration);
			exporter.exportReport();
		}
		finally
		{
			grx.dispose();
		}
		return canvas;
	}

	private static boolean isDark(int rgb)
	{
		// red is dark too, so that the dark pixels are the whole picture
		return (((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff)) / 3 < 128;
	}

	private static boolean isRed(int rgb)
	{
		return ((rgb >> 16) & 0xff) > 160 && ((rgb >> 8) & 0xff) < 100 && (rgb & 0xff) < 100;
	}

	/**
	 * The bounds of the pixels that match, in points.
	 */
	private static Rectangle2D bounds(BufferedImage image, int zoom, IntPredicate match)
	{
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if (match.test(image.getRGB(x, y)))
				{
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		return maxX < 0
			? null
			: new Rectangle2D.Double((double)minX / zoom, (double)minY / zoom, (double)(maxX + 1 - minX) / zoom, (double)(maxY + 1 - minY) / zoom);
	}

	/**
	 * Maps a point of the rotated image's frame to the page: the frame's top-left corner is the
	 * box's bottom-left for Left rotation, top-right for Right and bottom-right for UpsideDown.
	 */
	private static Point2D frameToPage(RotationEnum rotation, double x, double y, double boxX, double boxY)
	{
		switch (rotation)
		{
			case LEFT :
				return new Point2D.Double(boxX + y, boxY + AVAILABLE_HEIGHT - x);
			case RIGHT :
				return new Point2D.Double(boxX + AVAILABLE_WIDTH - y, boxY + x);
			case UPSIDE_DOWN :
				return new Point2D.Double(boxX + AVAILABLE_WIDTH - x, boxY + AVAILABLE_HEIGHT - y);
			case NONE :
			default :
				return new Point2D.Double(boxX + x, boxY + y);
		}
	}

	private void export(RecordingRenderer renderer, ScaleImageEnum scaleImage) throws JRException
	{
		JasperPrint print = new JasperPrint();
		print.setName("Graphics2DClipImage");
		print.setPageWidth(H_ALIGNS.length * V_ALIGNS.length * (BOX_WIDTH + GAP));
		print.setPageHeight(ROTATIONS.length * (BOX_HEIGHT + GAP));

		// elements are drawn in the order they are added, which the test relies on to match render calls
		JRBasePrintPage page = new JRBasePrintPage();
		for (int r = 0; r < ROTATIONS.length; r++)
		{
			for (int c = 0; c < H_ALIGNS.length * V_ALIGNS.length; c++)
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

		// at the default zoom and report DPI, the exporter's transform is the identity,
		// so the transforms the renderer records map straight to page points
		BufferedImage canvas = new BufferedImage(print.getPageWidth(), print.getPageHeight(), BufferedImage.TYPE_INT_RGB);
		Graphics2D grx = canvas.createGraphics();
		try
		{
			SimpleGraphics2DExporterOutput output = new SimpleGraphics2DExporterOutput();
			output.setGraphics2D(grx);

			JRGraphics2DExporter exporter = new JRGraphics2DExporter(new SimpleJasperReportsContext());
			exporter.setExporterInput(new SimpleExporterInput(print));
			exporter.setExporterOutput(output);
			exporter.exportReport();
		}
		finally
		{
			grx.dispose();
		}
	}

	private static void check(List<String> errors, String what, double actual, double expected)
	{
		checkWithin(errors, what, actual, expected, TOLERANCE);
	}

	private static void checkWithin(List<String> errors, String what, double actual, double expected, double tolerance)
	{
		if (Math.abs(actual - expected) > tolerance)
		{
			errors.add(String.format("%s: %.3f, expected %.3f", what, actual, expected));
		}
	}
}
