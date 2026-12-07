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
package net.sf.jasperreports.pdf.classic.producer;

import com.lowagie.text.pdf.PdfDestination;
import com.lowagie.text.pdf.PdfOutline;

import net.sf.jasperreports.pdf.common.PdfOutlineEntry;
import net.sf.jasperreports.pdf.common.PdfStructureEntry;

/**
 * 
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public class StandardPdfOutline implements PdfOutlineEntry
{

	private PdfOutline pdfOutline;

	public StandardPdfOutline(PdfOutline pdfOutline)
	{
		this.pdfOutline = pdfOutline;
	}

	@Override
	public PdfOutlineEntry createChild(String title)
	{
		PdfOutline childOutline = new PdfOutline(pdfOutline, pdfOutline.getPdfDestination(), title, false);
		return new StandardPdfOutline(childOutline);
	}

	@Override
	public PdfOutlineEntry createChild(String title, float left, float top,
			//not using the structure entry for now, as it is not supported by the classic producer
			PdfStructureEntry structureEntry)
	{
		PdfDestination destination = new PdfDestination(PdfDestination.XYZ, left, top, 0);
		PdfOutline childOutline = new PdfOutline(pdfOutline, destination, title, false);
		return new StandardPdfOutline(childOutline);
	}

}
