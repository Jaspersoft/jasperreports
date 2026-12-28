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

import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;

/**
 * A raster shown the way office formats show pictures: in a frame, turned about the frame's centre, with crops that
 * cut the picture to the frame. The picture is stretched so that the part the crops leave fills the frame; a negative
 * crop leaves a gap, so the picture spans frame width / (1 - left - right) and starts -left picture widths from the
 * frame's left edge. The frame clips the picture.
 * <p>
 * The raster itself is checked too: the symbol must fill it, with the marker the cell's fraction of it in its top-left
 * corner, within a pixel. Its placement is then taken from the model's marker fractions, so the geometry is checked
 * as exactly as the format writes it.
 * <p>
 * A {@link #cutOut cut out} raster holds only the part of the image the element shows, and the frame shows all of it:
 * the symbol and the marker are then measured in the raster, to the pixel, and placed through the frame.
 */
final class CroppedPicture
{
	// a raster's symbol and marker edges may fall inside a pixel
	private static final double CONTENT_TOLERANCE_PIXELS = 1;

	private final int page;
	private final Rectangle2D frame;
	private final double angle;
	private final double cropLeft;
	private final double cropTop;
	private final double cropRight;
	private final double cropBottom;
	private final byte[] data;
	private final boolean measured;

	/**
	 * @param page the page, from 0
	 * @param frame the frame before it is turned, in points on the page from its top-left corner
	 * @param angle the clockwise rotation about the frame's centre, in degrees
	 * @param cropLeft the crops, as fractions of the picture
	 * @param data the raster
	 */
	CroppedPicture(int page, Rectangle2D frame, double angle, double cropLeft, double cropTop, double cropRight, double cropBottom, byte[] data)
	{
		this(page, frame, angle, cropLeft, cropTop, cropRight, cropBottom, data, false);
	}

	private CroppedPicture(int page, Rectangle2D frame, double angle, double cropLeft, double cropTop, double cropRight, double cropBottom,
		byte[] data, boolean measured)
	{
		this.page = page;
		this.frame = frame;
		this.angle = angle;
		this.cropLeft = cropLeft;
		this.cropTop = cropTop;
		this.cropRight = cropRight;
		this.cropBottom = cropBottom;
		this.data = data;
		this.measured = measured;
	}

	/**
	 * A raster that holds only the part of the image the element shows, shown whole in the frame.
	 */
	static CroppedPicture cutOut(int page, Rectangle2D frame, double angle, byte[] data)
	{
		return new CroppedPicture(page, frame, angle, 0, 0, 0, 0, data, true);
	}

	/**
	 * Adds the picture to the observation of the element its frame's centre is in, and any problem with it to the errors.
	 */
	void addTo(Map<Cell, Observation> observations, List<String> errors)
	{
		Cell cell = ImageGrid.findCell(page, frame.getCenterX(), frame.getCenterY());
		if (cell == null)
		{
			errors.add("page " + (page + 1) + ": picture outside every element, frame " + ImageGrid.format(frame));
			return;
		}

		BufferedImage image;
		try
		{
			image = ImageIO.read(new ByteArrayInputStream(data));
		}
		catch (IOException e)
		{
			image = null;
		}
		if (image == null)
		{
			errors.add("page " + (page + 1) + " " + cell + ": unreadable picture");
			return;
		}
		int[] symbol = new int[4];
		int[] marker = new int[4];
		measure(image, symbol, marker);
		String contentError = measured ? null : checkContent(cell, image, symbol, marker);
		if (contentError != null)
		{
			errors.add("page " + (page + 1) + " " + cell + ": " + contentError);
		}

		double pictureWidth = frame.getWidth() / (1 - cropLeft - cropRight);
		double pictureHeight = frame.getHeight() / (1 - cropTop - cropBottom);
		AffineTransform transform = new AffineTransform();
		// to the element's coordinates
		transform.translate(-cell.getX(), -cell.getY());
		transform.rotate(Math.toRadians(angle), frame.getCenterX(), frame.getCenterY());
		AffineTransform placement = new AffineTransform(transform);
		placement.translate(frame.getX() - cropLeft * pictureWidth, frame.getY() - cropTop * pictureHeight);
		placement.scale(pictureWidth, pictureHeight);
		Rectangle2D clip = transform.createTransformedShape(frame).getBounds2D();

		Observation observation = observations.computeIfAbsent(cell, key -> new Observation());
		if (measured)
		{
			observation.addFill(ImageGrid.clip(placed(placement, symbol, image), clip), false);
			observation.addFill(ImageGrid.clip(placed(placement, marker, image), clip), true);
		}
		else
		{
			observation.addPicture(placement, clip, cell.getMarkerWidthFraction(), cell.getMarkerHeightFraction());
		}
	}

	/**
	 * Pixel bounds of the raster placed by the transform of its unit square; null when there are none.
	 */
	private static Rectangle2D placed(AffineTransform placement, int[] bounds, BufferedImage image)
	{
		if (bounds[0] == Integer.MAX_VALUE)
		{
			return null;
		}
		double width = image.getWidth();
		double height = image.getHeight();
		Rectangle2D fraction = new Rectangle2D.Double(bounds[0] / width, bounds[1] / height,
			(bounds[2] - bounds[0]) / width, (bounds[3] - bounds[1]) / height);
		return placement.createTransformedShape(fraction).getBounds2D();
	}

	/**
	 * The pixel bounds of the symbol, its black and red pixels, and of the marker, its red pixels.
	 */
	private static void measure(BufferedImage image, int[] symbol, int[] marker)
	{
		int width = image.getWidth();
		int height = image.getHeight();
		Arrays.fill(symbol, 0, 2, Integer.MAX_VALUE);
		Arrays.fill(symbol, 2, 4, Integer.MIN_VALUE);
		Arrays.fill(marker, 0, 2, Integer.MAX_VALUE);
		Arrays.fill(marker, 2, 4, Integer.MIN_VALUE);
		for (int y = 0; y < height; y++)
		{
			for (int x = 0; x < width; x++)
			{
				int argb = image.getRGB(x, y);
				if ((argb >>> 24) < 128)
				{
					continue;
				}
				int r = (argb >> 16) & 0xff;
				int g = (argb >> 8) & 0xff;
				int b = argb & 0xff;
				boolean red = r > 150 && g < 110 && b < 110;
				boolean dark = r < 128 && g < 128 && b < 128;
				if (red || dark)
				{
					extend(symbol, x, y);
				}
				if (red)
				{
					extend(marker, x, y);
				}
			}
		}
	}

	private static String checkContent(Cell cell, BufferedImage image, int[] symbol, int[] marker)
	{
		int width = image.getWidth();
		int height = image.getHeight();
		double markerWidth = cell.getMarkerWidthFraction() * width;
		double markerHeight = cell.getMarkerHeightFraction() * height;
		if (symbol[0] == Integer.MAX_VALUE || marker[0] == Integer.MAX_VALUE
			|| !near(symbol, 0, 0, width, height) || !near(marker, 0, 0, markerWidth, markerHeight))
		{
			return "picture " + width + " x " + height + " px shows the symbol at " + bounds(symbol) + " and the marker at " + bounds(marker)
				+ ", expected the whole picture and [0, 0 - " + String.format(Locale.ROOT, "%.1f, %.1f", markerWidth, markerHeight) + "]";
		}
		return null;
	}

	private static void extend(int[] bounds, int x, int y)
	{
		bounds[0] = Math.min(bounds[0], x);
		bounds[1] = Math.min(bounds[1], y);
		bounds[2] = Math.max(bounds[2], x + 1);
		bounds[3] = Math.max(bounds[3], y + 1);
	}

	private static boolean near(int[] bounds, double x0, double y0, double x1, double y1)
	{
		return Math.abs(bounds[0] - x0) <= CONTENT_TOLERANCE_PIXELS
			&& Math.abs(bounds[1] - y0) <= CONTENT_TOLERANCE_PIXELS
			&& Math.abs(bounds[2] - x1) <= CONTENT_TOLERANCE_PIXELS
			&& Math.abs(bounds[3] - y1) <= CONTENT_TOLERANCE_PIXELS;
	}

	private static String bounds(int[] bounds)
	{
		return bounds[0] == Integer.MAX_VALUE ? "none" : "[" + bounds[0] + ", " + bounds[1] + " - " + bounds[2] + ", " + bounds[3] + "]";
	}
}
