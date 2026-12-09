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
package net.sf.jasperreports.pdf;

import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.type.RunDirectionEnum;
import net.sf.jasperreports.pdf.common.PdfPhrase;
import net.sf.jasperreports.pdf.common.PdfTextAlignment;
import net.sf.jasperreports.pdf.common.TextDirection;


/**
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
public class PdfTextRenderer extends AbstractPdfTextRenderer
{
	/**
	 * 
	 */
	public PdfTextRenderer(
		JasperReportsContext jasperReportsContext, 
		boolean ignoreMissingFont,
		boolean defaultIndentFirstLine,
		boolean defaultJustifyLastLine
		)
	{
		super(
			jasperReportsContext, 
			ignoreMissingFont, 
			defaultIndentFirstLine,
			defaultJustifyLastLine
			);
	}
	
	
	@Override
	public void draw()
	{
		TabSegment segment = segments.get(segmentIndex);
		
		float advance = segment.layout.getVisibleAdvance();//getAdvance();
		
		if (bulletChunk != null)
		{
			PdfPhrase phrase = pdfProducer.createPhrase();
			pdfExporter.getPhrase(bulletChunk, bulletText, text, phrase, fontSizeScale);

			phrase.go(
				pdfExporter.toPoints(- htmlListIndent - 10 + x + drawPosX + leftOffsetFactor * advance),// + leftPadding
				pdfExporter.toPoints(pdfExporter.getCurrentPageFormat().getPageHeight()
					- y
					- topPadding
					- verticalAlignOffset
					//- text.getLeadingOffset()
					+ lineHeight
					- drawPosY),
				pdfExporter.toPoints(- 10 + x + drawPosX + leftOffsetFactor * advance),// + leftPadding
				pdfExporter.toPoints(pdfExporter.getCurrentPageFormat().getPageHeight()
					- y
					- topPadding
					- verticalAlignOffset
					//- text.getLeadingOffset()
					-400//+ lineHeight//FIXMETAB
					- drawPosY),
				pdfExporter.toPoints(lineHeight),
				0,
				PdfTextAlignment.RIGHT,
				TextDirection.LTR
				);
		}

		PdfPhrase phrase = pdfProducer.createPhrase();
		pdfExporter.getPhrase(segment.as, segment.text, text, phrase, fontSizeScale);
		
		phrase.go(
			pdfExporter.toPoints(x + drawPosX + leftOffsetFactor * advance),// + leftPadding
			pdfExporter.toPoints(pdfExporter.getCurrentPageFormat().getPageHeight()
				- y
				- topPadding
				- verticalAlignOffset
				//- text.getLeadingOffset()
				+ lineHeight
				- drawPosY),
			pdfExporter.toPoints(x + drawPosX + advance + rightOffsetFactor * advance),// + leftPadding
			pdfExporter.toPoints(pdfExporter.getCurrentPageFormat().getPageHeight()
				- y
				- topPadding
				- verticalAlignOffset
				//- text.getLeadingOffset()
				-400//+ lineHeight//FIXMETAB
				- drawPosY),
			pdfExporter.toPoints(lineHeight),//text.getLineSpacingFactor(),// * text.getFont().getSize(),
			0,
			horizontalAlignment == PdfTextAlignment.JUSTIFIED && (!segment.isLastLine || justifyLastLine) 
				? PdfTextAlignment.JUSTIFIED_ALL : horizontalAlignment,
			text.getRunDirection() == RunDirectionEnum.RTL
				? TextDirection.RTL : TextDirection.LTR
			);
	}


	@Override
	public boolean addActualText()
	{
		return false;
	}

}
