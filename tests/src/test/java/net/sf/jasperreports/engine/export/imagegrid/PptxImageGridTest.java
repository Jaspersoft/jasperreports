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

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Element;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.engine.export.ooxml.JRPptxExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

/**
 * Checks the image grid exported to PPTX, one slide per page, by reading each picture's frame from the slide: its
 * position and size (a:off, a:ext, in EMU from the slide's top-left corner), its rotation about its centre (a:xfrm rot,
 * in 1/60000 degrees, clockwise) and its crops (a:srcRect, in 1/100000 of the picture, negative where the picture is
 * smaller than the frame). The picture fills the frame with no fillRect insets; insets, flips and pictures in groups are
 * not expected and fail the test.
 */
public class PptxImageGridTest
{
	private static final String PRESENTATIONML = "http://schemas.openxmlformats.org/presentationml/2006/main";

	private static final double EMU_PER_POINT = 12700;

	// EMU are whole numbers, about 0.0001 pt, and the crops are rounded to 1/100000 of the picture
	private static final double TOLERANCE = 0.01;

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		JRPptxExporter exporter = new JRPptxExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
		exporter.exportReport();

		OfficePackage pptx = new OfficePackage(out.toByteArray());
		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		for (int page = 0; page < ImageGrid.Source.values().length; page++)
		{
			String slideName = "ppt/slides/slide" + (page + 1) + ".xml";
			Map<String, String> relationships = pptx.relationships(slideName);
			Element slide = pptx.xml(slideName);
			for (Element picture : OfficePackage.descendants(slide, PRESENTATIONML, "pic"))
			{
				try
				{
					readPicture(pptx, relationships, page, picture).addTo(observations, errors);
				}
				catch (IllegalArgumentException e)
				{
					errors.add("page " + (page + 1) + ": " + e.getMessage());
				}
			}
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors("PPTX", configuration, errors);
	}

	private static CroppedPicture readPicture(OfficePackage pptx, Map<String, String> relationships, int page, Element picture)
	{
		if (!"spTree".equals(((Element) picture.getParentNode()).getLocalName()))
		{
			throw new IllegalArgumentException("picture in " + picture.getParentNode().getLocalName());
		}
		Element blip = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "blip");
		String target = relationships.get(blip.getAttributeNS(OfficePackage.RELATIONSHIPS, "embed"));
		if (target == null)
		{
			throw new IllegalArgumentException("picture without image");
		}

		Element srcRect = OfficePackage.descendant(picture, OfficePackage.DRAWINGML, "srcRect");
		Element fillRect = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "fillRect");
		if (fillRect.hasAttributes())
		{
			throw new IllegalArgumentException("picture with fillRect insets");
		}

		Element xfrm = OfficePackage.requiredDescendant(picture, OfficePackage.DRAWINGML, "xfrm");
		if (xfrm.hasAttribute("flipH") || xfrm.hasAttribute("flipV"))
		{
			throw new IllegalArgumentException("flipped picture");
		}
		Element off = OfficePackage.requiredDescendant(xfrm, OfficePackage.DRAWINGML, "off");
		Element ext = OfficePackage.requiredDescendant(xfrm, OfficePackage.DRAWINGML, "ext");
		Rectangle2D frame = new Rectangle2D.Double(
			OfficePackage.requiredNumber(off, "x") / EMU_PER_POINT,
			OfficePackage.requiredNumber(off, "y") / EMU_PER_POINT,
			OfficePackage.requiredNumber(ext, "cx") / EMU_PER_POINT,
			OfficePackage.requiredNumber(ext, "cy") / EMU_PER_POINT
			);

		return new CroppedPicture(page, frame, OfficePackage.number(xfrm, "rot", 0) / 60000,
			OfficePackage.crop(srcRect, "l"), OfficePackage.crop(srcRect, "t"),
			OfficePackage.crop(srcRect, "r"), OfficePackage.crop(srcRect, "b"),
			pptx.get(target));
	}
}
