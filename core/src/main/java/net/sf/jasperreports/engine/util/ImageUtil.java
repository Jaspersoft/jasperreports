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
package net.sf.jasperreports.engine.util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataFormatImpl;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.w3c.dom.Node;

import net.sf.jasperreports.engine.JRImageAlignment;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.type.HorizontalImageAlignEnum;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.type.VerticalImageAlignEnum;

/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public final class ImageUtil
{
	private static final boolean checkExif;
	
	static
	{
		boolean drewFound = false;
		try
		{
			ImageUtil.class.getClassLoader().loadClass("com.drew.metadata.Metadata");
			drewFound = true;
		}
		catch (ClassNotFoundException e)
		{
			//nothing to do
		}
		checkExif = drewFound;
	}
	
	public static float getXAlignFactor(JRImageAlignment imageAlignment)
	{
		return getXAlignFactor(imageAlignment.getHorizontalImageAlign());
	}

	public static float getXAlignFactor(HorizontalImageAlignEnum horizontalAlign)
	{
		float xalignFactor = 0f;
		switch (horizontalAlign)
		{
			case RIGHT :
			{
				xalignFactor = 1f;
				break;
			}
			case CENTER :
			{
				xalignFactor = 0.5f;
				break;
			}
			case LEFT :
			default :
			{
				xalignFactor = 0f;
				break;
			}
		}
		return xalignFactor;
	}

	public static float getYAlignFactor(JRImageAlignment imageAlignment)
	{
		return getYAlignFactor(imageAlignment.getVerticalImageAlign());
	}

	public static float getYAlignFactor(VerticalImageAlignEnum verticalAlign)
	{
		float yalignFactor = 0f;
		switch (verticalAlign)
		{
			case BOTTOM :
			{
				yalignFactor = 1f;
				break;
			}
			case MIDDLE :
			{
				yalignFactor = 0.5f;
				break;
			}
			case TOP :
			default :
			{
				yalignFactor = 0f;
				break;
			}
		}
		return yalignFactor;
	}

	/**
	 *
	 */
	public static ExifOrientationEnum getExifOrientation(byte[] data)
	{
		ExifOrientationEnum exifOrientation = null;
		
		if (checkExif && JRTypeSniffer.isJPEG(data))
		{
			exifOrientation = ExifUtil.getExifOrientation(data);
		}
		
		return exifOrientation == null ? ExifOrientationEnum.NORMAL : exifOrientation;
	}

	/**
	 * Returns the pixel size of the image in the data and the resolution the data states, read from its header
	 * and metadata without decoding the pixels, or null when no installed image reader can read the data.
	 */
	public static ImageInfo getImageInfo(byte[] data)
	{
		// ImageIO.createImageInputStream would cache the stream in a temporary file, which costs far more than reading the header
		try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data)))
		{
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (readers.hasNext())
			{
				ImageReader reader = readers.next();
				try
				{
					reader.setInput(input, true, false);
					int width = reader.getWidth(0);
					int height = reader.getHeight(0);
					double[] resolution = getResolution(reader);
					return new ImageInfo(width, height, resolution[0], resolution[1]);
				}
				finally
				{
					reader.dispose();
				}
			}
		}
		catch (IOException e)
		{
			//nothing to do
		}
		return null;
	}

	/**
	 * Returns the horizontal and vertical resolution, in pixels per inch, that the image metadata states, with 0 for
	 * an axis it states none for, such as a PNG pHYs chunk or a JPEG JFIF segment that only gives the aspect ratio.
	 */
	private static double[] getResolution(ImageReader reader)
	{
		double[] resolution = new double[2];
		IIOMetadata metadata;
		try
		{
			metadata = reader.getImageMetadata(0);
		}
		catch (IOException e)
		{
			// unreadable metadata is not a reason to lose the pixel size, which was read before it
			return resolution;
		}
		if (metadata == null || !metadata.isStandardMetadataFormatSupported())
		{
			return resolution;
		}

		Node root = metadata.getAsTree(IIOMetadataFormatImpl.standardMetadataFormatName);
		for (Node dimension = root.getFirstChild(); dimension != null; dimension = dimension.getNextSibling())
		{
			if ("Dimension".equals(dimension.getNodeName()))
			{
				for (Node node = dimension.getFirstChild(); node != null; node = node.getNextSibling())
				{
					// the pixel size is in millimetres; the JDK's BMP reader names the nodes HorizontalPhysicalPixelSpacing
					// and VerticalPhysicalPixelSpacing instead of HorizontalPixelSize and VerticalPixelSize
					switch (node.getNodeName())
					{
						case "HorizontalPixelSize" :
						case "HorizontalPhysicalPixelSpacing" :
							resolution[0] = getResolution(node);
							break;
						case "VerticalPixelSize" :
						case "VerticalPhysicalPixelSpacing" :
							resolution[1] = getResolution(node);
							break;
						default :
							break;
					}
				}
			}
		}
		return resolution;
	}

	private static double getResolution(Node pixelSizeNode)
	{
		Node value = pixelSizeNode.getAttributes().getNamedItem("value");
		double millimetres = value == null ? 0 : Double.parseDouble(value.getNodeValue());
		return millimetres > 0 ? 25.4 / millimetres : 0;
	}

	/**
	 * Returns the report pixels in one unit of an image's natural size, as returned by
	 * {@link net.sf.jasperreports.renderers.DimensionRenderable#getDimension(net.sf.jasperreports.engine.JasperReportsContext) DimensionRenderable.getDimension()}.
	 * The natural size is in 1/72 inch, whatever the report DPI: Batik reads SVG sizes at 72 DPI and a raster's
	 * size is its pixel count. Report pixels are 1/reportDpi inch.
	 */
	public static double getNaturalSizeScale(int reportDpi)
	{
		return (double)reportDpi / JasperPrint.DEFAULT_REPORT_DPI;
	}

	/**
	 *
	 */
	public static RotationEnum getRotation(RotationEnum rotation, ExifOrientationEnum exifOrientation)
	{
		RotationEnum result = rotation;
		
		switch (exifOrientation)
		{
			case UPSIDE_DOWN :
				switch (rotation)
				{
					case NONE : result = RotationEnum.UPSIDE_DOWN; break;
					case LEFT : result = RotationEnum.RIGHT; break;
					case RIGHT : result = RotationEnum.LEFT; break;
					case UPSIDE_DOWN : result = RotationEnum.NONE; break;
				}
				break;
			case RIGHT :
				switch (rotation)
				{
					case NONE : result = RotationEnum.RIGHT; break;
					case LEFT : result = RotationEnum.NONE; break;
					case RIGHT : result = RotationEnum.UPSIDE_DOWN; break;
					case UPSIDE_DOWN : result = RotationEnum.LEFT; break;
				}
				break;
			case LEFT :
				switch (rotation)
				{
					case NONE : result = RotationEnum.LEFT; break;
					case LEFT : result = RotationEnum.UPSIDE_DOWN; break;
					case RIGHT : result = RotationEnum.NONE; break;
					case UPSIDE_DOWN : result = RotationEnum.RIGHT; break;
				}
				break;
			default :
			{
				break;
			}
		}
		
		return result;
	}
	
	/*
	 * This method is the result of tests alone and not the result of prior design or understanding of how image cropping works in the Microsoft document formats.
	 * Trial and error during tests were the only way to achieve desired output and this code is the result of this trial and error technique alone, 
	 * without actually understanding how image cropping works in these document formats.
	 */
	public static Insets getExifCrop(
		JRPrintImage image, 
		ExifOrientationEnum exifOrientation, 
		double cropTop, 
		double cropLeft, 
		double cropBottom, 
		double cropRight
		)
	{
		switch (image.getRotation())
		{
			case LEFT :
				switch (exifOrientation)
				{
					case UPSIDE_DOWN :
					{
						double t = cropLeft;
						cropLeft = cropRight;
						cropRight = t;
						t = cropTop;
						cropTop = cropBottom;
						cropBottom = t;
						break;
					}
					case RIGHT :
					{
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					}
					case LEFT :
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					case NORMAL :
					default :
						break;
				}
				break;
			case RIGHT :
				switch (exifOrientation)
				{
					case UPSIDE_DOWN :
					{
						double t = cropLeft;
						cropLeft = cropRight;
						cropRight = t;
						t = cropTop;
						cropTop = cropBottom;
						cropBottom = t;
						break;
					}
					case RIGHT :
					{
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					}
					case LEFT :
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					case NORMAL :
					default :
						break;
				}
				break;
			case UPSIDE_DOWN :
				switch (exifOrientation)
				{
					case UPSIDE_DOWN :
					{
						double t = cropLeft;
						cropLeft = cropRight;
						cropRight = t;
						t = cropTop;
						cropTop = cropBottom;
						cropBottom = t;
						break;
					}
					case RIGHT :
					{
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					}
					case LEFT :
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					case NORMAL :
					default :
						break;
				}
				break;
			case NONE :
			default :
				switch (exifOrientation)
				{
					case UPSIDE_DOWN :
					{
						double t = cropLeft;
						cropLeft = cropRight;
						cropRight = t;
						t = cropTop;
						cropTop = cropBottom;
						cropBottom = t;
						break;
					}
					case RIGHT :
					{
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						break;
					}
					case LEFT :
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							)
						{
							double t = cropTop;
							cropTop = cropBottom;
							cropBottom = t;
						}
						if (
							(image.getHorizontalImageAlign() == HorizontalImageAlignEnum.LEFT && image.getVerticalImageAlign() == VerticalImageAlignEnum.TOP)
							|| (image.getHorizontalImageAlign() == HorizontalImageAlignEnum.RIGHT && image.getVerticalImageAlign() == VerticalImageAlignEnum.BOTTOM)
							)
						{
							double t = cropLeft;
							cropLeft = cropRight;
							cropRight = t;
						}
						break;
					case NORMAL :
					default :
						break;
				}
				break;
		}
		return new Insets(cropTop, cropLeft, cropBottom, cropRight);
	}
	

	/**
	 * The pixel size of an image and the resolution its data states, in pixels per inch, or 0 for an axis
	 * it states none for.
	 */
	public static class ImageInfo
	{
		public final int width;
		public final int height;
		public final double horizontalDpi;
		public final double verticalDpi;

		public ImageInfo(int width, int height, double horizontalDpi, double verticalDpi)
		{
			this.width = width;
			this.height = height;
			this.horizontalDpi = horizontalDpi;
			this.verticalDpi = verticalDpi;
		}
	}


	/**
	 *
	 */
	public static class Insets
	{
		public final double top;
		public final double left;
		public final double bottom;
		public final double right;
		
		public Insets(double top, double left, double bottom, double right)
		{
			this.top = top;
			this.left = left;
			this.bottom = bottom;
			this.right = right;
		}
	}
}
