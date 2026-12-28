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
package net.sf.jasperreports.engine.export.imagegrid;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Dimension2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.Plot;
import org.jfree.chart.plot.PlotRenderingInfo;
import org.jfree.chart.plot.PlotState;
import org.jfree.chart.ui.RectangleInsets;

import net.sf.jasperreports.charts.util.ChartRenderableFactory;
import net.sf.jasperreports.charts.util.ChartUtil;
import net.sf.jasperreports.charts.util.DrawChartRendererFactory;
import net.sf.jasperreports.charts.util.ImageChartRendererFactory;
import net.sf.jasperreports.charts.util.SvgChartRendererFactory;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRBaseLineBox;
import net.sf.jasperreports.engine.base.JRBasePrintImage;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.export.ExcelAbstractExporter;
import net.sf.jasperreports.engine.type.HorizontalImageAlignEnum;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.ScaleImageEnum;
import net.sf.jasperreports.engine.type.VerticalImageAlignEnum;
import net.sf.jasperreports.engine.util.SimpleDimension2D;
import net.sf.jasperreports.renderers.AbstractRenderToImageAwareRenderer;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;

/**
 * The image grid the image grid tests export: one page per image source, each page 36 image elements in every
 * scale mode, rotation and alignment, at five configurations of report DPI and image DPI. The configurations
 * are the same physical page, so every exporter must place every image the same way at every configuration.
 * <p>
 * Every element is 120 x 78 pt with 3 pt padding, so 114 x 72 pt is available to its image, and has a 0.5 pt
 * blue border. Rows are the 3 scale modes times the 4 rotations; columns are the alignments Left/Top,
 * Center/Middle and Right/Bottom. Lengths are in points and converted to report pixels with the report DPI.
 * <p>
 * Every source shows the same symbol: a black rectangle with a red square marker in its top-left corner, 9 pt at
 * natural size. The model, {@link Cell#expected()}, gives the part of the symbol and of the marker each element
 * shows, in points from the element's top-left corner. The tests measure the same in each exporter's output and
 * compare.
 * <p>
 * The model: an image is aligned in its frame, which is the available area with its sides swapped for Left and
 * Right rotations; CLIP shows it at its natural size, RETAIN_SHAPE fits it into the frame keeping its proportions,
 * FILL_FRAME stretches it to the frame. The frame is then turned onto the available area and clipped to it.
 * A natural size is in points whatever the report DPI. A raster's natural size is its pixel count, whatever DPI its
 * data states. Charts have no natural size of their own: draw charts are drawn at the frame, and fill-time svg and
 * image charts are rendered at the frame, as the fill does, so they state the frame as natural size.
 * <p>
 * This is the DPI harness of the image rendering consistency investigation, without the viewers: the harness
 * rendered each export in LibreOffice, Chrome and pdfium and measured the pixels, these tests read the geometry
 * each exporter writes.
 */
public final class ImageGrid
{
	public static final double BOX_WIDTH = 120;
	public static final double BOX_HEIGHT = 78;
	public static final double PADDING = 3;
	public static final double AVAILABLE_WIDTH = BOX_WIDTH - 2 * PADDING;
	public static final double AVAILABLE_HEIGHT = BOX_HEIGHT - 2 * PADDING;
	public static final double GAP = 21;
	public static final double MARGIN = 21;
	public static final double MARKER = 9;
	public static final float BORDER = 0.5f;

	public static final double NATURAL_WIDTH = 60;
	public static final double NATURAL_HEIGHT = 36;
	// the rasters that state a resolution are 4 times larger, so 288 dpi would make them 60 x 36 pt
	public static final int STATED_DPI = 288;
	public static final double LARGE_NATURAL_WIDTH = 4 * NATURAL_WIDTH;
	public static final double LARGE_NATURAL_HEIGHT = 4 * NATURAL_HEIGHT;
	/**
	 * Not a whole number of report pixels at any report DPI used, so exporters that truncate it lose up to a pixel.
	 * Rounded to whole pixels it is 36, 48 and 72 px at 72, 96 and 144 DPI, multiples of 4, so that the marker,
	 * a quarter of the height, covers whole pixel rows in exporters that rasterize the SVG at its natural size.
	 * Of such heights, it is the one whose stretch factors PDF's two-decimal content stream rounds least.
	 */
	public static final double FRACTIONAL_NATURAL_HEIGHT = 35.76;

	public static final RotationEnum[] ROTATIONS = {RotationEnum.NONE, RotationEnum.LEFT, RotationEnum.RIGHT, RotationEnum.UPSIDE_DOWN};
	public static final ScaleImageEnum[] SCALES = {ScaleImageEnum.CLIP, ScaleImageEnum.RETAIN_SHAPE, ScaleImageEnum.FILL_FRAME};
	public static final HorizontalImageAlignEnum[] H_ALIGNS = {HorizontalImageAlignEnum.LEFT, HorizontalImageAlignEnum.CENTER, HorizontalImageAlignEnum.RIGHT};
	public static final VerticalImageAlignEnum[] V_ALIGNS = {VerticalImageAlignEnum.TOP, VerticalImageAlignEnum.MIDDLE, VerticalImageAlignEnum.BOTTOM};
	private static final double[] ALIGN_FACTORS = {0, 0.5, 1};

	public static final int ROWS = SCALES.length * ROTATIONS.length;
	/**
	 * The column names the metadata exporters take, one per grid column: each element has the one of its column.
	 */
	static final String[] COLUMN_NAMES = {"c0", "c1", "c2"};
	public static final int COLUMNS = H_ALIGNS.length;
	public static final double PAGE_WIDTH = 2 * MARGIN + COLUMNS * BOX_WIDTH + (COLUMNS - 1) * GAP;
	public static final double PAGE_HEIGHT = 2 * MARGIN + ROWS * BOX_HEIGHT + (ROWS - 1) * GAP;

	/**
	 * The image sources, one per page.
	 */
	public enum Source
	{
		/** PNG, 60 x 36 px, no resolution stated. */
		RASTER,
		/** PNG, 240 x 144 px, pHYs 288 dpi. */
		RASTER_PHYS,
		/** JPEG, 240 x 144 px, 288 dpi stated only in EXIF; its JFIF header states no density. */
		JPEG_EXIF,
		/** SVG data, 60 x 36. */
		SVG,
		/** SVG data, 60 x 35.76: a natural height that is not a whole number of report pixels at any report DPI used. */
		SVG_FRACTIONAL,
		/** Graphics2D renderer with a natural size of 60 x 36, like a barcode renderer. */
		G2D_DIM,
		/** Chart drawn at export time, no natural size. */
		CHART_DRAW,
		/** Chart rendered to SVG at fill time. */
		CHART_SVG,
		/** Chart rendered to a raster at fill time. */
		CHART_IMAGE;

		public boolean isChart()
		{
			return this == CHART_DRAW || this == CHART_SVG || this == CHART_IMAGE;
		}
	}

	/**
	 * A report DPI and, optionally, an image DPI.
	 */
	public static final class Configuration
	{
		private final int reportDpi;
		private final Integer imageDpi;

		Configuration(int reportDpi, Integer imageDpi)
		{
			this.reportDpi = reportDpi;
			this.imageDpi = imageDpi;
		}

		public int getReportDpi()
		{
			return reportDpi;
		}

		public Integer getImageDpi()
		{
			return imageDpi;
		}

		@Override
		public String toString()
		{
			return "report DPI " + reportDpi + (imageDpi == null ? "" : ", image DPI " + imageDpi);
		}
	}

	private static final List<Configuration> CONFIGURATIONS = Collections.unmodifiableList(Arrays.asList(
		new Configuration(72, null),
		new Configuration(96, null),
		new Configuration(144, null),
		new Configuration(72, 300),
		new Configuration(144, 300)
		));

	private static final List<Cell> CELLS;
	static
	{
		List<Cell> cells = new ArrayList<>();
		for (Source source : Source.values())
		{
			for (int row = 0; row < ROWS; row++)
			{
				for (int col = 0; col < COLUMNS; col++)
				{
					cells.add(new Cell(source.ordinal(), source, row, col));
				}
			}
		}
		CELLS = Collections.unmodifiableList(cells);
	}

	private static final Map<String, JasperPrint> PRINTS = new ConcurrentHashMap<>();

	private ImageGrid()
	{
	}

	/**
	 * One image element: its page, source, scale mode, rotation, alignment and position on the page in points.
	 */
	public static final class Cell
	{
		private final int page;
		private final Source source;
		private final int row;
		private final int col;

		Cell(int page, Source source, int row, int col)
		{
			this.page = page;
			this.source = source;
			this.row = row;
			this.col = col;
		}

		public int getPage()
		{
			return page;
		}

		public Source getSource()
		{
			return source;
		}

		public int getRow()
		{
			return row;
		}

		public int getColumn()
		{
			return col;
		}

		public ScaleImageEnum getScale()
		{
			return SCALES[row / ROTATIONS.length];
		}

		public RotationEnum getRotation()
		{
			return ROTATIONS[row % ROTATIONS.length];
		}

		public HorizontalImageAlignEnum getHorizontalAlign()
		{
			return H_ALIGNS[col];
		}

		public VerticalImageAlignEnum getVerticalAlign()
		{
			return V_ALIGNS[col];
		}

		/**
		 * The element's left edge on the page, in points.
		 */
		public double getX()
		{
			return MARGIN + col * (BOX_WIDTH + GAP);
		}

		/**
		 * The element's top edge on the page, in points from the top.
		 */
		public double getY()
		{
			return MARGIN + row * (BOX_HEIGHT + GAP);
		}

		public boolean isTurned()
		{
			RotationEnum rotation = getRotation();
			return rotation == RotationEnum.LEFT || rotation == RotationEnum.RIGHT;
		}

		/**
		 * The frame the image is aligned in: the available area, its sides swapped for Left and Right.
		 */
		public double getFrameWidth()
		{
			return isTurned() ? AVAILABLE_HEIGHT : AVAILABLE_WIDTH;
		}

		public double getFrameHeight()
		{
			return isTurned() ? AVAILABLE_WIDTH : AVAILABLE_HEIGHT;
		}

		/**
		 * The image's intended natural size in points.
		 */
		public double getNaturalWidth()
		{
			switch (source)
			{
				case RASTER_PHYS:
				case JPEG_EXIF:
					return LARGE_NATURAL_WIDTH;
				case CHART_DRAW:
				case CHART_SVG:
				case CHART_IMAGE:
					return getFrameWidth();
				default:
					return NATURAL_WIDTH;
			}
		}

		public double getNaturalHeight()
		{
			switch (source)
			{
				case RASTER_PHYS:
				case JPEG_EXIF:
					return LARGE_NATURAL_HEIGHT;
				case SVG_FRACTIONAL:
					return FRACTIONAL_NATURAL_HEIGHT;
				case CHART_DRAW:
				case CHART_SVG:
				case CHART_IMAGE:
					return getFrameHeight();
				default:
					return NATURAL_HEIGHT;
			}
		}

		/**
		 * The marker's width as a fraction of the image's.
		 */
		public double getMarkerWidthFraction()
		{
			return source.isChart() ? MARKER / getFrameWidth() : MARKER / NATURAL_WIDTH;
		}

		public double getMarkerHeightFraction()
		{
			return source.isChart() ? MARKER / getFrameHeight() : MARKER / NATURAL_HEIGHT;
		}

		/**
		 * The available area, which clips the image, in points from the element's top-left corner.
		 */
		public static Rectangle2D getAvailableArea()
		{
			return new Rectangle2D.Double(PADDING, PADDING, AVAILABLE_WIDTH, AVAILABLE_HEIGHT);
		}

		/**
		 * The model: the transform that takes the image's unit square, with y down and (0, 0) its top-left
		 * corner, to points from the element's top-left corner.
		 */
		public AffineTransform getExpectedPlacement()
		{
			double frameWidth = getFrameWidth();
			double frameHeight = getFrameHeight();
			double naturalWidth = getNaturalWidth();
			double naturalHeight = getNaturalHeight();
			double width;
			double height;
			switch (getScale())
			{
				case CLIP:
					width = naturalWidth;
					height = naturalHeight;
					break;
				case RETAIN_SHAPE:
					double ratio = Math.min(frameWidth / naturalWidth, frameHeight / naturalHeight);
					width = naturalWidth * ratio;
					height = naturalHeight * ratio;
					break;
				default:
					width = frameWidth;
					height = frameHeight;
					break;
			}
			double factor = ALIGN_FACTORS[col];
			AffineTransform transform = new AffineTransform();
			transform.translate(PADDING + AVAILABLE_WIDTH / 2, PADDING + AVAILABLE_HEIGHT / 2);
			transform.rotate(Math.toRadians(getAngle()));
			transform.translate(-frameWidth / 2, -frameHeight / 2);
			transform.translate(factor * (frameWidth - width), factor * (frameHeight - height));
			transform.scale(width, height);
			return transform;
		}

		/**
		 * The rotation in degrees, clockwise on a page with y down.
		 */
		public int getAngle()
		{
			switch (getRotation())
			{
				case LEFT:
					return -90;
				case RIGHT:
					return 90;
				case UPSIDE_DOWN:
					return 180;
				default:
					return 0;
			}
		}

		public Observation expected()
		{
			return Observation.ofPicture(getExpectedPlacement(), getAvailableArea(), getMarkerWidthFraction(), getMarkerHeightFraction());
		}

		@Override
		public String toString()
		{
			return source + " " + getScale().getName() + " " + getRotation().getName() + " " + getHorizontalAlign().getName()
				+ "/" + getVerticalAlign().getName();
		}
	}

	/**
	 * What an element shows: the visible part of the symbol and of its red marker,
	 * in points from the element's top-left corner. The marker is null when none of it shows.
	 */
	public static final class Observation
	{
		private Rectangle2D symbol;
		private Rectangle2D marker;

		public Rectangle2D getSymbol()
		{
			return symbol;
		}

		public Rectangle2D getMarker()
		{
			return marker;
		}

		/**
		 * Adds a filled area; red areas are the marker, red and black ones the symbol.
		 */
		public void addFill(Rectangle2D area, boolean red)
		{
			if (area == null || area.isEmpty())
			{
				return;
			}
			symbol = union(symbol, area);
			if (red)
			{
				marker = union(marker, area);
			}
		}

		/**
		 * Adds an image drawn with the given transform from its unit square, with y down, and clipped:
		 * the image is the symbol, its top-left corner the marker.
		 */
		public void addPicture(AffineTransform placement, Rectangle2D clip, double markerWidthFraction, double markerHeightFraction)
		{
			addFill(clip(placement.createTransformedShape(new Rectangle2D.Double(0, 0, 1, 1)).getBounds2D(), clip), false);
			addFill(clip(placement.createTransformedShape(new Rectangle2D.Double(0, 0, markerWidthFraction, markerHeightFraction)).getBounds2D(), clip), true);
		}

		public static Observation ofPicture(AffineTransform placement, Rectangle2D clip, double markerWidthFraction, double markerHeightFraction)
		{
			Observation observation = new Observation();
			observation.addPicture(placement, clip, markerWidthFraction, markerHeightFraction);
			return observation;
		}

		private static Rectangle2D union(Rectangle2D a, Rectangle2D b)
		{
			if (a == null)
			{
				return (Rectangle2D) b.clone();
			}
			Rectangle2D union = new Rectangle2D.Double();
			Rectangle2D.union(a, b, union);
			return union;
		}

		@Override
		public String toString()
		{
			return "symbol " + format(symbol) + ", marker " + format(marker);
		}
	}

	/**
	 * The intersection, or null when the two don't overlap; a null clip clips nothing.
	 */
	public static Rectangle2D clip(Rectangle2D area, Rectangle2D clip)
	{
		if (area == null)
		{
			return null;
		}
		if (clip == null)
		{
			return area;
		}
		double x0 = Math.max(area.getMinX(), clip.getMinX());
		double y0 = Math.max(area.getMinY(), clip.getMinY());
		double x1 = Math.min(area.getMaxX(), clip.getMaxX());
		double y1 = Math.min(area.getMaxY(), clip.getMaxY());
		// areas that only touch the clip, or are thinner than float noise, show nothing
		if (x1 - x0 < 1e-3 || y1 - y0 < 1e-3)
		{
			return null;
		}
		return new Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0);
	}

	public static String format(Rectangle2D r)
	{
		return r == null ? "none" : String.format(Locale.ROOT, "[%.2f, %.2f - %.2f, %.2f]", r.getMinX(), r.getMinY(), r.getMaxX(), r.getMaxY());
	}

	public static Object[][] configurationData()
	{
		Object[][] data = new Object[CONFIGURATIONS.size()][];
		for (int i = 0; i < data.length; i++)
		{
			data[i] = new Object[]{CONFIGURATIONS.get(i)};
		}
		return data;
	}

	public static List<Cell> getCells()
	{
		return CELLS;
	}

	/**
	 * The cell whose element contains the point, in points on the page from its top-left corner, or null.
	 */
	public static Cell findCell(int page, double x, double y)
	{
		for (Cell cell : CELLS)
		{
			if (cell.getPage() == page
				&& x >= cell.getX() && x <= cell.getX() + BOX_WIDTH
				&& y >= cell.getY() && y <= cell.getY() + BOX_HEIGHT)
			{
				return cell;
			}
		}
		return null;
	}

	/**
	 * Compares each cell's observation with the model; a missing observation is an empty element.
	 */
	public static List<String> compare(Map<Cell, Observation> observations, double tolerance)
	{
		List<String> errors = new ArrayList<>();
		for (Cell cell : CELLS)
		{
			Observation expected = cell.expected();
			Observation actual = observations.get(cell);
			String error = null;
			if (actual == null || actual.getSymbol() == null)
			{
				error = "nothing shown";
			}
			else if (!matches(actual.getSymbol(), expected.getSymbol(), tolerance)
				|| !matches(actual.getMarker(), expected.getMarker(), tolerance))
			{
				error = actual.toString();
			}
			if (error != null)
			{
				errors.add("page " + (cell.getPage() + 1) + " " + cell + ": " + error + ", expected " + expected);
			}
		}
		return errors;
	}

	private static boolean matches(Rectangle2D actual, Rectangle2D expected, double tolerance)
	{
		if (actual == null || expected == null)
		{
			return actual == expected;
		}
		return Math.abs(actual.getMinX() - expected.getMinX()) <= tolerance
			&& Math.abs(actual.getMinY() - expected.getMinY()) <= tolerance
			&& Math.abs(actual.getMaxX() - expected.getMaxX()) <= tolerance
			&& Math.abs(actual.getMaxY() - expected.getMaxY()) <= tolerance;
	}

	/**
	 * Fails with every error, or with the first ones when there are many: the cells that are wrong, and what the test
	 * could not read or place in a cell.
	 */
	public static void assertNoErrors(String exporter, Configuration configuration, List<String> errors)
	{
		if (!errors.isEmpty())
		{
			int shown = Math.min(errors.size(), 40);
			throw new AssertionError(errors.size() + " errors in " + exporter + " at " + configuration + ", " + CELLS.size() + " cells checked"
				+ (shown < errors.size() ? ", the first " + shown : "") + ":\n" + String.join("\n", errors.subList(0, shown)));
		}
	}

	public static JasperReportsContext context(Configuration configuration)
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		if (configuration.getImageDpi() != null)
		{
			context.setProperty(Renderable.PROPERTY_IMAGE_DPI, configuration.getImageDpi().toString());
		}
		return context;
	}

	/**
	 * The grid at the configuration, built once per configuration. Exporters don't change a JasperPrint.
	 */
	public static JasperPrint getPrint(Configuration configuration)
	{
		return PRINTS.computeIfAbsent(configuration.toString(), key ->
		{
			try
			{
				return createPrint(configuration);
			}
			catch (JRException | IOException e)
			{
				throw new IllegalStateException(e);
			}
		});
	}

	/**
	 * A length in points as a whole number of report pixels; every length of the grid is one at every report DPI used.
	 */
	public static int toPixels(double points, int reportDpi)
	{
		double pixels = points * reportDpi / 72d;
		if (Math.abs(pixels - Math.rint(pixels)) > 1e-9)
		{
			throw new IllegalStateException(points + " pt is not a whole number of pixels at " + reportDpi + " dpi");
		}
		return (int) Math.rint(pixels);
	}

	private static JasperPrint createPrint(Configuration configuration) throws JRException, IOException
	{
		int dpi = configuration.getReportDpi();
		JasperReportsContext context = context(configuration);

		JasperPrint print = new JasperPrint();
		print.setName("ImageGrid");
		print.setDpi(dpi);
		print.setPageWidth(toPixels(PAGE_WIDTH, dpi));
		print.setPageHeight(toPixels(PAGE_HEIGHT, dpi));
		if (configuration.getImageDpi() != null)
		{
			print.setProperty(Renderable.PROPERTY_IMAGE_DPI, configuration.getImageDpi().toString());
		}

		// the area the fill renders a chart for: the element less its padding, turned with the image
		JRBaseLineBox chartBox = new JRBaseLineBox(null);
		chartBox.setPadding(toPixels(PADDING, dpi));

		for (Source source : Source.values())
		{
			JRBasePrintPage page = new JRBasePrintPage();
			Renderable shared = createRenderer(source);
			for (Cell cell : CELLS)
			{
				if (cell.getSource() != source)
				{
					continue;
				}
				JRBasePrintImage image = new JRBasePrintImage(print.getDefaultStyleProvider());
				image.setX(toPixels(cell.getX(), dpi));
				image.setY(toPixels(cell.getY(), dpi));
				image.setWidth(toPixels(BOX_WIDTH, dpi));
				image.setHeight(toPixels(BOX_HEIGHT, dpi));
				image.getLineBox().setPadding(toPixels(PADDING, dpi));
				image.getLineBox().getPen().setLineWidth(BORDER);
				image.getLineBox().getPen().setLineColor(Color.BLUE);
				image.setScaleImage(cell.getScale());
				image.setRotation(cell.getRotation());
				image.setHorizontalImageAlign(cell.getHorizontalAlign());
				image.setVerticalImageAlign(cell.getVerticalAlign());
				image.setUsingCache(false);
				image.getPropertiesMap().setProperty(ExcelAbstractExporter.PROPERTY_COLUMN_NAME, COLUMN_NAMES[cell.getColumn()]);
				Renderable renderer = shared;
				if (source.isChart())
				{
					Rectangle2D area = ChartUtil.getRenderingArea(image.getWidth(), image.getHeight(), chartBox, cell.getRotation());
					ChartRenderableFactory factory = source == Source.CHART_DRAW ? new DrawChartRendererFactory()
						: source == Source.CHART_SVG ? new SvgChartRendererFactory() : new ImageChartRendererFactory();
					renderer = factory.getRenderable(context, chart(), null, area, dpi);
				}
				image.setRenderer(renderer);
				page.addElement(image);
			}
			print.addPage(page);
		}
		return print;
	}

	private static Renderable createRenderer(Source source) throws IOException
	{
		switch (source)
		{
			case RASTER:
				return SimpleDataRenderer.getInstance(png((int) NATURAL_WIDTH, (int) NATURAL_HEIGHT, (int) MARKER, null));
			case RASTER_PHYS:
				return SimpleDataRenderer.getInstance(png((int) LARGE_NATURAL_WIDTH, (int) LARGE_NATURAL_HEIGHT, 4 * (int) MARKER, STATED_DPI));
			case JPEG_EXIF:
				return SimpleDataRenderer.getInstance(jpegWithExifDensity((int) LARGE_NATURAL_WIDTH, (int) LARGE_NATURAL_HEIGHT, 4 * (int) MARKER, STATED_DPI));
			case SVG:
				return SimpleDataRenderer.getInstance(svg(NATURAL_HEIGHT));
			case SVG_FRACTIONAL:
				return SimpleDataRenderer.getInstance(svg(FRACTIONAL_NATURAL_HEIGHT));
			case G2D_DIM:
				return new SymbolRenderer();
			default:
				// charts are rendered per element
				return null;
		}
	}

	/**
	 * Natural size 60 x 36, like a barcode renderer; draws the symbol scaled to the rectangle it is given.
	 */
	public static class SymbolRenderer extends AbstractRenderToImageAwareRenderer implements Graphics2DRenderable, DimensionRenderable
	{
		private static final long serialVersionUID = 1L;

		@Override
		public Dimension2D getDimension(JasperReportsContext context)
		{
			return new SimpleDimension2D(NATURAL_WIDTH, NATURAL_HEIGHT);
		}

		@Override
		public void render(JasperReportsContext context, Graphics2D grx, Rectangle2D rectangle)
		{
			drawSymbol(grx, rectangle, MARKER * rectangle.getWidth() / NATURAL_WIDTH, MARKER * rectangle.getHeight() / NATURAL_HEIGHT);
		}
	}

	/**
	 * A plot that draws the symbol in chart units: its marker is 9 chart units, which charts show as 9 pt.
	 */
	public static class SymbolPlot extends Plot
	{
		private static final long serialVersionUID = 1L;

		@Override
		public String getPlotType()
		{
			return "Symbol";
		}

		@Override
		public void draw(Graphics2D grx, Rectangle2D area, Point2D anchor, PlotState parentState, PlotRenderingInfo info)
		{
			drawSymbol(grx, area, MARKER, MARKER);
		}
	}

	static void drawSymbol(Graphics2D grx, Rectangle2D rectangle, double markerWidth, double markerHeight)
	{
		grx.setColor(Color.BLACK);
		grx.fill(rectangle);
		grx.setColor(Color.RED);
		grx.fill(new Rectangle2D.Double(rectangle.getX(), rectangle.getY(), markerWidth, markerHeight));
	}

	static JFreeChart chart()
	{
		SymbolPlot plot = new SymbolPlot();
		plot.setInsets(RectangleInsets.ZERO_INSETS);
		plot.setOutlineVisible(false);
		JFreeChart chart = new JFreeChart(null, null, plot, false);
		chart.setPadding(RectangleInsets.ZERO_INSETS);
		chart.setBorderVisible(false);
		chart.setBackgroundPaint(Color.WHITE);
		return chart;
	}

	private static BufferedImage symbolImage(int width, int height, int marker, int type)
	{
		BufferedImage image = new BufferedImage(width, height, type);
		Graphics2D grx = image.createGraphics();
		drawSymbol(grx, new Rectangle2D.Double(0, 0, width, height), marker, marker);
		grx.dispose();
		return image;
	}

	static byte[] png(int width, int height, int marker, Integer dpi) throws IOException
	{
		BufferedImage image = symbolImage(width, height, marker, BufferedImage.TYPE_INT_ARGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		if (dpi == null)
		{
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		}
		ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
		try
		{
			ImageWriteParam param = writer.getDefaultWriteParam();
			IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
			IIOMetadataNode phys = new IIOMetadataNode("pHYs");
			String pixelsPerMeter = Long.toString(Math.round(dpi / 0.0254));
			phys.setAttribute("pixelsPerUnitXAxis", pixelsPerMeter);
			phys.setAttribute("pixelsPerUnitYAxis", pixelsPerMeter);
			phys.setAttribute("unitSpecifier", "meter");
			IIOMetadataNode root = new IIOMetadataNode("javax_imageio_png_1.0");
			root.appendChild(phys);
			metadata.mergeTree("javax_imageio_png_1.0", root);
			try (ImageOutputStream ios = ImageIO.createImageOutputStream(out))
			{
				writer.setOutput(ios);
				writer.write(null, new IIOImage(image, null, metadata), param);
			}
		}
		finally
		{
			writer.dispose();
		}
		return out.toByteArray();
	}

	/**
	 * A JPEG whose JFIF header states no density (units 0, aspect 1:1), with an EXIF segment stating the resolution
	 * in dots per inch, as cameras write them.
	 */
	static byte[] jpegWithExifDensity(int width, int height, int marker, int dpi) throws IOException
	{
		BufferedImage image = symbolImage(width, height, marker, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		try
		{
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(1f);
			try (ImageOutputStream ios = ImageIO.createImageOutputStream(out))
			{
				writer.setOutput(ios);
				// the default JFIF header: density units 0, 1:1
				writer.write(null, new IIOImage(image, null, null), param);
			}
		}
		finally
		{
			writer.dispose();
		}
		byte[] jpeg = out.toByteArray();
		if ((jpeg[2] & 0xff) != 0xff || (jpeg[3] & 0xff) != 0xe0)
		{
			throw new IllegalStateException("JPEG without JFIF segment");
		}
		// the EXIF segment goes right after the JFIF one
		int insertAt = 4 + (((jpeg[4] & 0xff) << 8) | (jpeg[5] & 0xff));
		byte[] exif = exifResolutionSegment(dpi);
		byte[] result = new byte[jpeg.length + exif.length];
		System.arraycopy(jpeg, 0, result, 0, insertAt);
		System.arraycopy(exif, 0, result, insertAt, exif.length);
		System.arraycopy(jpeg, insertAt, result, insertAt + exif.length, jpeg.length - insertAt);
		return result;
	}

	/**
	 * APP1 segment with a big-endian TIFF structure holding one IFD: XResolution, YResolution and ResolutionUnit inches.
	 */
	private static byte[] exifResolutionSegment(int dpi)
	{
		ByteArrayOutputStream tiff = new ByteArrayOutputStream();
		// header: MM, 42, first IFD at offset 8
		write(tiff, 'M', 'M', 0, 42, 0, 0, 0, 8);
		int entries = 3;
		int valuesOffset = 8 + 2 + entries * 12 + 4;
		write(tiff, 0, entries);
		// XResolution (0x011a), RATIONAL (5), count 1, offset of the value
		writeEntry(tiff, 0x011a, 5, 1, valuesOffset);
		// YResolution (0x011b)
		writeEntry(tiff, 0x011b, 5, 1, valuesOffset + 8);
		// ResolutionUnit (0x0128), SHORT (3), count 1, value 2 = inches, left-justified in the value field
		writeEntry(tiff, 0x0128, 3, 1, 2 << 16);
		// no next IFD
		writeInt(tiff, 0);
		// the two rationals: dpi / 1
		writeInt(tiff, dpi);
		writeInt(tiff, 1);
		writeInt(tiff, dpi);
		writeInt(tiff, 1);

		byte[] tiffBytes = tiff.toByteArray();
		byte[] header = "Exif\0\0".getBytes(StandardCharsets.ISO_8859_1);
		int length = 2 + header.length + tiffBytes.length;
		ByteArrayOutputStream segment = new ByteArrayOutputStream();
		write(segment, 0xff, 0xe1, length >> 8, length & 0xff);
		segment.write(header, 0, header.length);
		segment.write(tiffBytes, 0, tiffBytes.length);
		return segment.toByteArray();
	}

	private static void writeEntry(ByteArrayOutputStream out, int tag, int type, int count, int value)
	{
		write(out, tag >> 8, tag & 0xff, type >> 8, type & 0xff);
		writeInt(out, count);
		writeInt(out, value);
	}

	private static void writeInt(ByteArrayOutputStream out, int value)
	{
		write(out, value >>> 24, (value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff);
	}

	private static void write(ByteArrayOutputStream out, int... bytes)
	{
		for (int b : bytes)
		{
			out.write(b);
		}
	}

	/**
	 * The symbol drawn in a 60 x 36 view box and stretched to the given height, so that the marker stays the same
	 * fraction of the image.
	 */
	static byte[] svg(double height)
	{
		int width = (int) NATURAL_WIDTH;
		int viewHeight = (int) NATURAL_HEIGHT;
		int marker = (int) MARKER;
		String svg = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
			+ "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + width + "\" height=\"" + height + "\""
			+ " viewBox=\"0 0 " + width + " " + viewHeight + "\" preserveAspectRatio=\"none\">"
			+ "<rect x=\"0\" y=\"0\" width=\"" + width + "\" height=\"" + viewHeight + "\" fill=\"#000000\"/>"
			+ "<rect x=\"0\" y=\"0\" width=\"" + marker + "\" height=\"" + marker + "\" fill=\"#ff0000\"/>"
			+ "</svg>";
		return svg.getBytes(StandardCharsets.UTF_8);
	}
}
