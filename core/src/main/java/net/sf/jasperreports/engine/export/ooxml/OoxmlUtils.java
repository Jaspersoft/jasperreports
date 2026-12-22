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
package net.sf.jasperreports.engine.export.ooxml;

import java.nio.charset.StandardCharsets;
import java.security.DigestException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import net.sf.jasperreports.engine.JRRuntimeException;
import net.sf.jasperreports.engine.PrintPageFormat;
import net.sf.jasperreports.engine.export.ooxml.type.PaperSizeEnum;

/**
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
public final class OoxmlUtils 
{

	public static PaperSizeEnum getSuitablePaperSize(PrintPageFormat pageFormat, int dpi)
	{
		if (pageFormat != null)
		{
			return getSuitablePaperSize(pageFormat.getPageWidth(), pageFormat.getPageHeight(), dpi);
		}
		return PaperSizeEnum.UNDEFINED;
	}

	public static PaperSizeEnum getSuitablePaperSize(int pageWidth, int pageHeight, int dpi)
	{
		if (pageWidth != 0 && pageHeight != 0)
		{
			long mmPageWidth = Math.round((pageWidth / (double)dpi) * 25.4);
			long mmPageHeight = Math.round((pageHeight / (double)dpi) * 25.4);

			for (PaperSizeEnum paperSize : PaperSizeEnum.values())
			{
				if (
					((paperSize.getWidth() == mmPageWidth) && (paperSize.getHeight() == mmPageHeight)) 
					|| ((paperSize.getHeight() == mmPageWidth) && (paperSize.getWidth() == mmPageHeight))
					)
				{
					return paperSize;
				}
			}
		}
		return PaperSizeEnum.UNDEFINED;
	}
	
	public static byte[] sha512(String text, byte[] salt, int spinCount) 
	{
		MessageDigest digest = null;
		try
		{
			digest = MessageDigest.getInstance("SHA-512");
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new JRRuntimeException(e);
		}
		digest.update(salt);

		byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_16LE));
		byte[] spin = new byte[4]; // int size
		
		try 
		{
			for (int i = 0; i < spinCount; i++)
			{
				spin[0] = (byte) ( ( i        ) & 0xFF );
				spin[1] = (byte) ( ( i >>> 8  ) & 0xFF );
				spin[2] = (byte) ( ( i >>> 16 ) & 0xFF );
				spin[3] = (byte) ( ( i >>> 24 ) & 0xFF );
				
				digest.reset();
				digest.update(hash);
				digest.update(spin);
				digest.digest(hash, 0, hash.length);
			}
		}
		catch (DigestException e)
		{
			throw new JRRuntimeException(e);
		}
		
		return hash;
	}
	
	public static byte[] getSalt()
	{
		SecureRandom random = new SecureRandom();
		byte[] salt = new byte[16];
		random.nextBytes(salt);
		return salt;
	}

	/**
	 * Returns the <code>a:srcRect</code> and <code>a:stretch</code> elements that place a picture inside its frame,
	 * given the picture's insets from the frame edges, as fractions of the frame, negative where the picture
	 * overflows the frame.
	 * <p>
	 * The insets could be written as <code>a:fillRect</code> insets, but LibreOffice ignores those and stretches
	 * the picture to the whole frame. So they are written as the equivalent <code>a:srcRect</code> crop instead,
	 * in fractions of the picture: negative where the picture is smaller than the frame, which pads it, and positive
	 * where it overflows, which crops it. The picture spans <code>1 - left - right</code> of the frame width,
	 * so an inset of <code>left</code> frame widths is a crop of <code>-left / (1 - left - right)</code> picture widths,
	 * and likewise for the height.
	 */
	static String getPictureCrop(double insetLeft, double insetTop, double insetRight, double insetBottom)
	{
		double width = 1 - insetLeft - insetRight;
		double height = 1 - insetTop - insetBottom;
		// a picture with no width or height in the frame shows nothing, and dividing by its size would give infinite crops
		double cropLeft = width > 0 ? -insetLeft / width : 0;
		double cropRight = width > 0 ? -insetRight / width : 0;
		double cropTop = height > 0 ? -insetTop / height : 0;
		double cropBottom = height > 0 ? -insetBottom / height : 0;
		return "<a:srcRect"
			+ " l=\"" + Math.round(100000 * cropLeft) + "\""
			+ " t=\"" + Math.round(100000 * cropTop) + "\""
			+ " r=\"" + Math.round(100000 * cropRight) + "\""
			+ " b=\"" + Math.round(100000 * cropBottom) + "\""
			+ "/><a:stretch><a:fillRect/></a:stretch>";
	}

}
