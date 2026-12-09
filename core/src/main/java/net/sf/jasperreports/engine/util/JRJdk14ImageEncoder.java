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

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.type.ImageTypeEnum;


/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public class JRJdk14ImageEncoder extends JRAbstractImageEncoder
{
	private static final String EXCEPTION_MESSAGE_KEY_IMAGE_WRITER_NOT_FOUND = "util.jdk14.image.writer.not.found";
	
	@Override
	public byte[] encode(BufferedImage bi, ImageTypeEnum imageType) throws JRException
	{
		String formatName = null;

		switch (imageType)
		{
			case GIF :
			{
				formatName = "gif";
				break;
			}
			case PNG :
			{
				formatName = "png";
				break;
			}
			case TIFF :
			{
				formatName = "tiff";
				break;
			}
			case JPEG :
			case UNKNOWN :
			default:
			{
				formatName = "jpeg";
				break;
			}
		}
		
		boolean success = false;
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		
		// a plain stream would make ImageIO cache the output in a temporary file, which is much slower than caching it in memory;
		// closing the image stream flushes the cached output into the byte array stream
		try (ImageOutputStream output = new MemoryCacheImageOutputStream(baos))
		{
			success = ImageIO.write(bi, formatName, output);
		}
		catch (IOException e)
		{
			throw new JRException(e);
		}
		
		if (!success)
		{
			throw 
				new JRException(
					EXCEPTION_MESSAGE_KEY_IMAGE_WRITER_NOT_FOUND,
					new Object[]{formatName});
		}
		
		return baos.toByteArray();
	}


}
