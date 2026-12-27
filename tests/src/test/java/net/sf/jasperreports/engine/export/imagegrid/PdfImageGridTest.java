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
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openpdf.text.pdf.PRStream;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfObject;
import org.openpdf.text.pdf.PdfReader;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.pdf.JRPdfExporter;

/**
 * Checks the image grid exported to PDF, by interpreting the content of each page: the transform and the clip
 * in force, black and red fills, and raster images, through the form XObjects the exporter draws images in.
 * Fills are the symbol and its marker as drawn; a raster image is placed as a picture, whose marker is the part
 * the source draws it in.
 * <p>
 * Clips are kept as rectangles: the exporter clips to the bounding boxes of forms and to rectangles, at
 * multiples of 90 degrees.
 */
public class PdfImageGridTest
{
	// PDF numbers are written with 2 decimals, scale factors too: a 60 x 36 template filling a turned 72 x 114 frame
	// is scaled by 3.17 instead of 114 / 36, so it comes out 0.12 pt longer
	private static final double TOLERANCE = 0.15;

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException, IOException
	{
		ByteArrayOutputStream pdf = new ByteArrayOutputStream();
		JRPdfExporter exporter = new JRPdfExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(pdf));
		exporter.exportReport();

		Map<Cell, Observation> observations = new HashMap<>();
		PdfReader reader = new PdfReader(pdf.toByteArray());
		try
		{
			Assert.assertEquals(reader.getNumberOfPages(), ImageGrid.Source.values().length, "pages");
			for (int page = 0; page < reader.getNumberOfPages(); page++)
			{
				PdfDictionary pageDictionary = reader.getPageN(page + 1);
				Interpreter interpreter = new Interpreter(page, observations);
				interpreter.run(reader.getPageContent(page + 1), pageDictionary.getAsDict(PdfName.RESOURCES));
			}
		}
		finally
		{
			reader.close();
		}

		List<String> errors = ImageGrid.compare(observations, TOLERANCE);
		ImageGrid.assertNoErrors("PDF", configuration, errors);
	}

	private static class GraphicsState implements Cloneable
	{
		AffineTransform transform = new AffineTransform();
		// in page coordinates, y up; null clips nothing
		Rectangle2D clip;
		double[] fill = {0, 0, 0};

		@Override
		protected GraphicsState clone()
		{
			try
			{
				GraphicsState copy = (GraphicsState) super.clone();
				copy.transform = new AffineTransform(transform);
				copy.fill = fill.clone();
				return copy;
			}
			catch (CloneNotSupportedException e)
			{
				throw new IllegalStateException(e);
			}
		}
	}

	/**
	 * Interprets a content stream and the forms it draws, recording fills and images per cell.
	 */
	private static class Interpreter
	{
		private final int page;
		private final Map<Cell, Observation> observations;

		private GraphicsState state = new GraphicsState();
		private final Deque<GraphicsState> stack = new ArrayDeque<>();
		// the bounds of the current path, in page coordinates
		private Rectangle2D path;
		private boolean clipPending;
		private final List<Object> operands = new ArrayList<>();

		Interpreter(int page, Map<Cell, Observation> observations)
		{
			this.page = page;
			this.observations = observations;
		}

		void run(byte[] content, PdfDictionary resources) throws IOException
		{
			Tokenizer tokenizer = new Tokenizer(content);
			Object token;
			while ((token = tokenizer.next()) != null)
			{
				if (token instanceof Operator)
				{
					execute(((Operator) token).name, resources);
					operands.clear();
				}
				else
				{
					operands.add(token);
				}
			}
		}

		private double number(int index)
		{
			return (Double) operands.get(index);
		}

		private void execute(String operator, PdfDictionary resources) throws IOException
		{
			switch (operator)
			{
				case "q":
					stack.push(state.clone());
					break;
				case "Q":
					state = stack.pop();
					break;
				case "cm":
					state.transform.concatenate(new AffineTransform(number(0), number(1), number(2), number(3), number(4), number(5)));
					break;
				case "re":
					addToPath(state.transform.createTransformedShape(new Rectangle2D.Double(number(0), number(1), number(2), number(3))).getBounds2D());
					break;
				case "m":
				case "l":
					addPoint(number(0), number(1));
					break;
				case "c":
					addPoint(number(0), number(1));
					addPoint(number(2), number(3));
					addPoint(number(4), number(5));
					break;
				case "v":
				case "y":
					addPoint(number(0), number(1));
					addPoint(number(2), number(3));
					break;
				case "W":
				case "W*":
					clipPending = true;
					break;
				case "f":
				case "F":
				case "f*":
				case "B":
				case "B*":
				case "b":
				case "b*":
					fill();
					endPath();
					break;
				case "n":
				case "S":
				case "s":
					endPath();
					break;
				case "g":
					state.fill = new double[]{number(0), number(0), number(0)};
					break;
				case "rg":
					state.fill = new double[]{number(0), number(1), number(2)};
					break;
				case "k":
					state.fill = new double[]{(1 - number(0)) * (1 - number(3)), (1 - number(1)) * (1 - number(3)), (1 - number(2)) * (1 - number(3))};
					break;
				case "sc":
				case "scn":
					if (operands.size() == 3 && operands.get(2) instanceof Double)
					{
						state.fill = new double[]{number(0), number(1), number(2)};
					}
					else if (operands.size() == 1 && operands.get(0) instanceof Double)
					{
						state.fill = new double[]{number(0), number(0), number(0)};
					}
					break;
				case "Do":
					draw((String) operands.get(0), resources);
					break;
				default:
					// text, line styles, graphics state dictionaries: nothing an image shows
					break;
			}
		}

		private void addPoint(double x, double y)
		{
			Point2D point = state.transform.transform(new Point2D.Double(x, y), null);
			addToPath(new Rectangle2D.Double(point.getX(), point.getY(), 0, 0));
		}

		private void addToPath(Rectangle2D bounds)
		{
			if (path == null)
			{
				path = bounds;
			}
			else
			{
				path = path.createUnion(bounds);
			}
		}

		private void endPath()
		{
			if (clipPending && path != null)
			{
				state.clip = state.clip == null ? path : state.clip.createIntersection(path);
			}
			clipPending = false;
			path = null;
		}

		private void fill()
		{
			if (path == null)
			{
				return;
			}
			double[] c = state.fill;
			boolean black = c[0] < 0.1 && c[1] < 0.1 && c[2] < 0.1;
			boolean red = c[0] > 0.9 && c[1] < 0.1 && c[2] < 0.1;
			if (black || red)
			{
				Rectangle2D shown = ImageGrid.clip(path, state.clip);
				if (shown != null)
				{
					Cell cell = cellOf(shown);
					if (cell != null)
					{
						observation(cell).addFill(toElement(shown, cell), red);
					}
				}
			}
		}

		private void draw(String name, PdfDictionary resources) throws IOException
		{
			PdfDictionary xobjects = resources == null ? null : resources.getAsDict(PdfName.XOBJECT);
			PdfObject object = xobjects == null ? null : PdfReader.getPdfObject(xobjects.get(new PdfName(name)));
			Assert.assertTrue(object instanceof PRStream, "XObject " + name + " not found");
			PRStream stream = (PRStream) object;
			PdfName subtype = stream.getAsName(PdfName.SUBTYPE);
			if (PdfName.FORM.equals(subtype))
			{
				stack.push(state.clone());
				PdfArray matrix = stream.getAsArray(PdfName.MATRIX);
				if (matrix != null)
				{
					state.transform.concatenate(new AffineTransform(
						matrix.getAsNumber(0).doubleValue(), matrix.getAsNumber(1).doubleValue(),
						matrix.getAsNumber(2).doubleValue(), matrix.getAsNumber(3).doubleValue(),
						matrix.getAsNumber(4).doubleValue(), matrix.getAsNumber(5).doubleValue()));
				}
				PdfArray bbox = stream.getAsArray(PdfName.BBOX);
				double x0 = bbox.getAsNumber(0).doubleValue();
				double y0 = bbox.getAsNumber(1).doubleValue();
				Rectangle2D box = state.transform.createTransformedShape(new Rectangle2D.Double(x0, y0,
					bbox.getAsNumber(2).doubleValue() - x0, bbox.getAsNumber(3).doubleValue() - y0)).getBounds2D();
				state.clip = state.clip == null ? box : state.clip.createIntersection(box);
				PdfDictionary formResources = stream.getAsDict(PdfName.RESOURCES);
				new Interpreter(this, state).run(PdfReader.getStreamBytes(stream), formResources == null ? resources : formResources);
				state = stack.pop();
			}
			else if (PdfName.IMAGE.equals(subtype))
			{
				// the image is the unit square, its top-left corner at (0, 1)
				Rectangle2D bounds = state.transform.createTransformedShape(new Rectangle2D.Double(0, 0, 1, 1)).getBounds2D();
				Rectangle2D shown = ImageGrid.clip(bounds, state.clip);
				Cell cell = shown == null ? null : cellOf(shown);
				if (cell != null)
				{
					// from the picture's unit square, y down, to the image space, y up, to the page, then to the element, y down
					AffineTransform placement = toElementTransform(cell);
					placement.concatenate(state.transform);
					placement.concatenate(new AffineTransform(1, 0, 0, -1, 0, 1));
					Rectangle2D clip = state.clip == null ? null : toElement(state.clip, cell);
					observation(cell).addPicture(placement, clip, cell.getMarkerWidthFraction(), cell.getMarkerHeightFraction());
				}
			}
		}

		private Interpreter(Interpreter parent, GraphicsState state)
		{
			this(parent.page, parent.observations);
			this.state = state.clone();
		}

		private Observation observation(Cell cell)
		{
			return observations.computeIfAbsent(cell, key -> new Observation());
		}

		/**
		 * The cell whose element holds the middle of the area, in page coordinates.
		 */
		private Cell cellOf(Rectangle2D area)
		{
			return ImageGrid.findCell(page, area.getCenterX(), ImageGrid.PAGE_HEIGHT - area.getCenterY());
		}

		/**
		 * From page coordinates, y up, to points from the element's top-left corner, y down.
		 */
		private static AffineTransform toElementTransform(Cell cell)
		{
			return new AffineTransform(1, 0, 0, -1, -cell.getX(), ImageGrid.PAGE_HEIGHT - cell.getY());
		}

		private static Rectangle2D toElement(Rectangle2D area, Cell cell)
		{
			return toElementTransform(cell).createTransformedShape(area).getBounds2D();
		}
	}

	private static class Operator
	{
		final String name;

		Operator(String name)
		{
			this.name = name;
		}
	}

	/**
	 * Splits content into numbers (Double), names (String, without the slash) and operators; strings, arrays and
	 * dictionaries are operands no operator used here reads, and are skipped.
	 */
	private static class Tokenizer
	{
		private final byte[] data;
		private int position;

		Tokenizer(byte[] data)
		{
			this.data = data;
		}

		Object next()
		{
			while (true)
			{
				skipWhitespace();
				if (position >= data.length)
				{
					return null;
				}
				char c = (char) (data[position] & 0xff);
				if (c == '%')
				{
					while (position < data.length && data[position] != '\n' && data[position] != '\r')
					{
						position++;
					}
				}
				else if (c == '/')
				{
					position++;
					return word();
				}
				else if (c == '(')
				{
					skipString();
					return "";
				}
				else if (c == '<' && position + 1 < data.length && data[position + 1] != '<')
				{
					// a hex string
					while (position < data.length && data[position] != '>')
					{
						position++;
					}
					position++;
					return "";
				}
				else if (c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}')
				{
					// the delimiters of dictionaries and arrays; their contents are read as operands no operator here uses
					position++;
				}
				else if (c == '+' || c == '-' || c == '.' || (c >= '0' && c <= '9'))
				{
					return Double.parseDouble(word());
				}
				else
				{
					String word = word();
					if ("BI".equals(word))
					{
						skipInlineImage();
						continue;
					}
					return new Operator(word);
				}
			}
		}

		private void skipWhitespace()
		{
			while (position < data.length && isWhitespace(data[position]))
			{
				position++;
			}
		}

		private static boolean isWhitespace(byte b)
		{
			return b == ' ' || b == '\n' || b == '\r' || b == '\t' || b == '\f' || b == 0;
		}

		private static boolean isDelimiter(byte b)
		{
			return b == '/' || b == '(' || b == ')' || b == '<' || b == '>' || b == '[' || b == ']' || b == '{' || b == '}' || b == '%';
		}

		private String word()
		{
			int start = position;
			while (position < data.length && !isWhitespace(data[position]) && !isDelimiter(data[position]))
			{
				position++;
			}
			return new String(data, start, position - start, StandardCharsets.ISO_8859_1);
		}

		private void skipString()
		{
			int depth = 0;
			do
			{
				byte b = data[position++];
				if (b == '\\')
				{
					position++;
				}
				else if (b == '(')
				{
					depth++;
				}
				else if (b == ')')
				{
					depth--;
				}
			}
			while (depth > 0 && position < data.length);
		}

		private void skipInlineImage()
		{
			while (position + 1 < data.length && !(data[position] == 'E' && data[position + 1] == 'I'
				&& (position == 0 || isWhitespace(data[position - 1]))))
			{
				position++;
			}
			position += 2;
		}
	}
}
