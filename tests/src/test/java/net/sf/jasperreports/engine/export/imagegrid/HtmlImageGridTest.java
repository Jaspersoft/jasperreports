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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.export.HtmlExporter;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Cell;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Configuration;
import net.sf.jasperreports.engine.export.imagegrid.ImageGrid.Observation;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleHtmlExporterOutput;
import net.sf.jasperreports.export.SimpleHtmlReportConfiguration;
import net.sf.jasperreports.util.Base64Util;

/**
 * Checks the image grid exported to HTML with embedded images, by laying out what the exporter writes the way a
 * browser does, for the markup the exporter uses:
 * <ul>
 * <li>the page table: column widths from its first row, row heights from each row; an element's cell has its
 * padding, and half its border inside, as cells with collapsed borders do;</li>
 * <li>images placed in a relatively positioned box: an absolutely positioned &lt;img&gt;, an &lt;svg&gt;, or a
 * rotated box holding a background image or an &lt;svg&gt;, all clipped to their boxes;</li>
 * <li>images in the cell itself, an &lt;img&gt; or &lt;svg&gt; aligned by the cell's text-align and vertical-align,
 * its missing side from the image's proportions;</li>
 * <li>SVG: viewports, viewBox and preserveAspectRatio, transforms, clip paths, and black and red fills.</li>
 * </ul>
 * Raster images are placed as pictures, whose marker is the part the source draws it in; SVG fills are the symbol
 * and its marker as drawn. Lengths are CSS px, which the exporter writes as points.
 * <p>
 * Markup of another shape fails the test, so that a change in the exporter's markup is noticed rather than misread.
 */
public class HtmlImageGridTest
{
	// lengths are written with up to 2 decimals
	private static final double TOLERANCE = 0.01;

	private static final Pattern PAGE = Pattern.compile("<table id=\"JR_PAGE_ANCHOR_0_(\\d+)\"");
	private static final Pattern ROW = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL);
	private static final Pattern CELL = Pattern.compile("<td([^>]*)>(.*?)</td>", Pattern.DOTALL);
	private static final Pattern START_TAG = Pattern.compile("^<(\\w+)((?:\\s+[\\w:-]+=\"[^\"]*\")*)\\s*/?>");
	private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:-]+)=\"([^\"]*)\"");
	private static final Pattern LENGTH = Pattern.compile("^(-?[\\d.]+)(px)?$");

	@DataProvider
	public Object[][] configurations()
	{
		return ImageGrid.configurationData();
	}

	@Test(dataProvider = "configurations")
	public void imageGrid(Configuration configuration) throws JRException, IOException
	{
		StringWriter html = new StringWriter();
		HtmlExporter exporter = new HtmlExporter(ImageGrid.context(configuration));
		exporter.setExporterInput(new SimpleExporterInput(ImageGrid.getPrint(configuration)));
		SimpleHtmlReportConfiguration reportConfiguration = new SimpleHtmlReportConfiguration();
		reportConfiguration.setEmbedImage(true);
		exporter.setConfiguration(reportConfiguration);
		exporter.setExporterOutput(new SimpleHtmlExporterOutput(html));
		exporter.exportReport();

		Map<Cell, Observation> observations = new HashMap<>();
		List<String> errors = new ArrayList<>();
		String text = html.toString();
		Matcher page = PAGE.matcher(text);
		List<Integer> pageStarts = new ArrayList<>();
		while (page.find())
		{
			pageStarts.add(page.start());
		}
		Assert.assertEquals(pageStarts.size(), ImageGrid.Source.values().length, "pages");
		for (int p = 0; p < pageStarts.size(); p++)
		{
			// a page table holds no other table
			int end = text.indexOf("</table>", pageStarts.get(p));
			readPage(p, text.substring(pageStarts.get(p), end), observations, errors);
		}

		errors.addAll(ImageGrid.compare(observations, TOLERANCE));
		ImageGrid.assertNoErrors("HTML", configuration, errors);
	}

	private static void readPage(int page, String table, Map<Cell, Observation> observations, List<String> errors)
	{
		Matcher row = ROW.matcher(table);
		Assert.assertTrue(row.find(), "page " + (page + 1) + " has no rows");
		// the first row sets the column widths
		List<Double> columns = new ArrayList<>();
		Matcher cell = CELL.matcher(row.group(1));
		while (cell.find())
		{
			columns.add(length(style(attributes(cell.group(1)).get("style")).get("width")));
		}

		// the svg ids of the page, the first of each
		Map<String, Element> ids = new HashMap<>();
		double y = 0;
		while (row.find())
		{
			String rowTag = table.substring(row.start(), table.indexOf('>', row.start()) + 1);
			double rowHeight = length(style(attributes(rowTag).get("style")).get("height"));
			double x = 0;
			int column = 0;
			cell = CELL.matcher(row.group(1));
			while (cell.find())
			{
				Map<String, String> attributes = attributes(cell.group(1));
				int span = attributes.containsKey("colspan") ? Integer.parseInt(attributes.get("colspan")) : 1;
				double width = 0;
				for (int i = 0; i < span; i++)
				{
					width += columns.get(column + i);
				}
				String content = cell.group(2).trim();
				if (!content.isEmpty())
				{
					Cell gridCell = ImageGrid.findCell(page, x + width / 2, y + rowHeight / 2);
					if (gridCell == null || Math.abs(gridCell.getX() - x) > TOLERANCE || Math.abs(gridCell.getY() - y) > TOLERANCE
						|| Math.abs(ImageGrid.BOX_WIDTH - width) > TOLERANCE || Math.abs(ImageGrid.BOX_HEIGHT - rowHeight) > TOLERANCE)
					{
						errors.add(String.format("page %d: cell at %.2f, %.2f, %.2f x %.2f is not an element", page + 1, x, y, width, rowHeight));
					}
					else
					{
						try
						{
							observations.put(gridCell, readCell(gridCell, style(attributes.get("style")), content, width, rowHeight, ids));
						}
						catch (IllegalArgumentException e)
						{
							errors.add("page " + (page + 1) + " " + gridCell + ": " + e.getMessage());
						}
					}
				}
				x += width;
				column += span;
			}
			y += rowHeight;
		}
	}

	/**
	 * What one element's cell shows, in points from the element's top-left corner.
	 */
	private static Observation readCell(Cell cell, Map<String, String> cellStyle, String content, double width, double height,
		Map<String, Element> ids)
	{
		// padding, and half the collapsed border
		double inset = length(cellStyle.get("padding")) + borderWidth(cellStyle.get("border")) / 2;
		Rectangle2D contentBox = new Rectangle2D.Double(inset, inset, width - 2 * inset, height - 2 * inset);
		if (cellStyle.containsKey("height") && Math.abs(length(cellStyle.get("height")) - contentBox.getHeight()) > TOLERANCE)
		{
			throw new IllegalArgumentException("cell height " + cellStyle.get("height") + " in a " + contentBox.getHeight() + " content box");
		}
		AffineTransform origin = AffineTransform.getTranslateInstance(inset, inset);

		Observation observation = new Observation();
		Tag tag = Tag.first(content);
		if (tag.name.equals("div"))
		{
			Map<String, String> style = style(tag.attributes.get("style"));
			expect(style, "position", "relative");
			expect(style, "overflow", "hidden");
			expect(style, "width", "100%");
			expect(style, "height", "100%");
			readPositioned(cell, tag.inner(content), origin, contentBox, contentBox.getWidth(), contentBox.getHeight(), observation, ids);
		}
		else
		{
			// in the cell's flow, aligned by the cell
			double horizontal = factor(cellStyle.get("text-align"), "left", "center", "right");
			double vertical = factor(cellStyle.get("vertical-align"), "top", "middle", "bottom");
			Map<String, String> style = tag.name.equals("img") ? style(tag.attributes.get("style")) : tag.attributes;
			Double imageWidth = style.containsKey("width") ? length(style.get("width")) : null;
			Double imageHeight = style.containsKey("height") ? length(style.get("height")) : null;
			double ratio;
			if (tag.name.equals("img"))
			{
				BufferedImage raster = raster(tag.attributes.get("src"));
				ratio = (double) raster.getHeight() / raster.getWidth();
			}
			else if (tag.name.equals("svg"))
			{
				double[] viewBox = numbers(tag.attributes.get("viewBox"));
				ratio = viewBox[3] / viewBox[2];
			}
			else
			{
				throw new IllegalArgumentException("unexpected markup: " + abbreviate(content));
			}
			if (imageWidth == null && imageHeight == null)
			{
				throw new IllegalArgumentException("image without size: " + abbreviate(content));
			}
			double w = imageWidth != null ? imageWidth : imageHeight / ratio;
			double h = imageHeight != null ? imageHeight : imageWidth * ratio;
			AffineTransform transform = new AffineTransform(origin);
			transform.translate(horizontal * (contentBox.getWidth() - w), vertical * (contentBox.getHeight() - h));
			if (tag.name.equals("img"))
			{
				transform.scale(w, h);
				// nothing clips content in the cell's flow
				observation.addPicture(transform, null, cell.getMarkerWidthFraction(), cell.getMarkerHeightFraction());
			}
			else
			{
				new SvgReader(observation, ids).svg(svgDocument(content), transform, null, w, h);
			}
		}
		return observation;
	}

	/**
	 * The content of a relatively positioned box: an absolutely positioned image or a rotated box, or an svg.
	 */
	private static void readPositioned(Cell cell, String content, AffineTransform origin, Rectangle2D clip,
		double boxWidth, double boxHeight, Observation observation, Map<String, Element> ids)
	{
		Tag tag = Tag.first(content);
		Map<String, String> style = style(tag.attributes.get("style"));
		if (tag.name.equals("img"))
		{
			expect(style, "position", "absolute");
			AffineTransform transform = new AffineTransform(origin);
			transform.translate(length(style.get("left")), length(style.get("top")));
			transform.scale(length(style.get("width")), length(style.get("height")));
			observation.addPicture(transform, clip, cell.getMarkerWidthFraction(), cell.getMarkerHeightFraction());
		}
		else if (tag.name.equals("svg"))
		{
			new SvgReader(observation, ids).svg(svgDocument(content), origin, clip,
				length(tag.attributes.get("width"), boxWidth), length(tag.attributes.get("height"), boxHeight));
		}
		else if (tag.name.equals("div"))
		{
			// a rotated box, turned about its centre
			expect(style, "position", "absolute");
			expect(style, "overflow", "hidden");
			double width = length(style.get("width"));
			double height = length(style.get("height"));
			AffineTransform transform = new AffineTransform(origin);
			transform.translate(length(style.get("left")), length(style.get("top")));
			transform.translate(width / 2, height / 2);
			transform.rotate(Math.toRadians(angle(style.get("transform"))));
			transform.translate(-width / 2, -height / 2);
			Rectangle2D boxClip = ImageGrid.clip(transform.createTransformedShape(new Rectangle2D.Double(0, 0, width, height)).getBounds2D(), clip);
			String inner = tag.inner(content);
			Tag innerTag = Tag.first(inner);
			Map<String, String> innerStyle = style(innerTag.attributes.get("style"));
			if (innerTag.name.equals("svg"))
			{
				new SvgReader(observation, ids).svg(svgDocument(inner), transform, boxClip,
					length(innerTag.attributes.get("width"), width), length(innerTag.attributes.get("height"), height));
			}
			else if (innerTag.name.equals("div") && innerStyle.containsKey("background-image"))
			{
				expect(innerStyle, "width", "100%");
				expect(innerStyle, "height", "100%");
				expect(innerStyle, "background-repeat", "no-repeat");
				addBackground(cell, innerStyle, transform, boxClip, width, height, observation);
			}
			else
			{
				throw new IllegalArgumentException("unexpected markup in a rotated box: " + abbreviate(inner));
			}
		}
		else
		{
			throw new IllegalArgumentException("unexpected markup: " + abbreviate(content));
		}
	}

	private static void addBackground(Cell cell, Map<String, String> style, AffineTransform box, Rectangle2D clip,
		double width, double height, Observation observation)
	{
		Matcher url = Pattern.compile("^url\\('([^']*)'\\)$").matcher(style.get("background-image"));
		Assert.assertTrue(url.matches(), "background-image " + style.get("background-image"));
		BufferedImage raster = raster(url.group(1));
		String size = style.get("background-size");
		double imageWidth;
		double imageHeight;
		if (size == null || size.equals("auto"))
		{
			imageWidth = raster.getWidth();
			imageHeight = raster.getHeight();
		}
		else if (size.equals("contain"))
		{
			double scale = Math.min(width / raster.getWidth(), height / raster.getHeight());
			imageWidth = raster.getWidth() * scale;
			imageHeight = raster.getHeight() * scale;
		}
		else if (size.equals("100% 100%"))
		{
			imageWidth = width;
			imageHeight = height;
		}
		else
		{
			String[] sides = size.split("\\s+");
			imageWidth = length(sides[0]);
			imageHeight = length(sides[1]);
		}
		String[] position = style.get("background-position").split("\\s+");
		AffineTransform transform = new AffineTransform(box);
		transform.translate(factor(position[0], "left", "center", "right") * (width - imageWidth),
			factor(position[1], "top", "center", "bottom") * (height - imageHeight));
		transform.scale(imageWidth, imageHeight);
		observation.addPicture(transform, clip, cell.getMarkerWidthFraction(), cell.getMarkerHeightFraction());
	}

	/**
	 * Draws the black and red fills of an svg into an observation, clipped to viewports and clip paths.
	 */
	private static class SvgReader
	{
		private final Observation observation;
		private final Map<String, Element> ids;

		/**
		 * The ids are those of the whole page: a browser resolves a reference to the first element in the page with
		 * that id, whichever svg it is in.
		 */
		SvgReader(Observation observation, Map<String, Element> ids)
		{
			this.observation = observation;
			this.ids = ids;
		}

		/**
		 * The outermost svg, its viewport at the origin of the transform, of the given size.
		 */
		void svg(Element root, AffineTransform transform, Rectangle2D clip, double width, double height)
		{
			collectIds(root);
			viewport(root, transform, clip, 0, 0, width, height, "black");
		}

		private void collectIds(Element element)
		{
			if (element.hasAttribute("id"))
			{
				ids.putIfAbsent(element.getAttribute("id"), element);
			}
			for (Element child : HtmlImageGridTest.children(element))
			{
				collectIds(child);
			}
		}

		private void viewport(Element svg, AffineTransform transform, Rectangle2D clip, double x, double y, double width, double height, String fill)
		{
			// an svg clips to its viewport
			Rectangle2D viewportClip = ImageGrid.clip(transform.createTransformedShape(new Rectangle2D.Double(x, y, width, height)).getBounds2D(), clip);
			if (viewportClip == null)
			{
				return;
			}
			AffineTransform inner = new AffineTransform(transform);
			inner.translate(x, y);
			if (svg.hasAttribute("viewBox"))
			{
				double[] viewBox = numbers(svg.getAttribute("viewBox"));
				double scaleX = width / viewBox[2];
				double scaleY = height / viewBox[3];
				String[] aspect = (svg.hasAttribute("preserveAspectRatio") ? svg.getAttribute("preserveAspectRatio") : "xMidYMid meet").split("\\s+");
				double translateX = 0;
				double translateY = 0;
				if (!aspect[0].equals("none"))
				{
					boolean slice = aspect.length > 1 && aspect[1].equals("slice");
					double scale = slice ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
					scaleX = scale;
					scaleY = scale;
					double alignX = aspect[0].startsWith("xMin") ? 0 : aspect[0].startsWith("xMid") ? 0.5 : 1;
					double alignY = aspect[0].endsWith("YMin") ? 0 : aspect[0].endsWith("YMid") ? 0.5 : 1;
					translateX = alignX * (width - viewBox[2] * scale);
					translateY = alignY * (height - viewBox[3] * scale);
				}
				inner.translate(translateX, translateY);
				inner.scale(scaleX, scaleY);
				inner.translate(-viewBox[0], -viewBox[1]);
			}
			drawChildren(svg, inner, viewportClip, fill(svg, fill), width, height);
		}

		private void drawChildren(Element parent, AffineTransform transform, Rectangle2D clip, String fill, double viewportWidth, double viewportHeight)
		{
			for (Element child : HtmlImageGridTest.children(parent))
			{
				element(child, transform, clip, fill, viewportWidth, viewportHeight);
			}
		}

		private void element(Element element, AffineTransform transform, Rectangle2D clip, String fill, double viewportWidth, double viewportHeight)
		{
			String name = element.getTagName();
			switch (name)
			{
				case "svg":
					viewport(element, transform, clip,
						length(element.getAttribute("x"), 0), length(element.getAttribute("y"), 0),
						length(element.getAttribute("width"), viewportWidth), length(element.getAttribute("height"), viewportHeight),
						fill);
					break;
				case "g":
				{
					AffineTransform inner = new AffineTransform(transform);
					if (element.hasAttribute("transform"))
					{
						inner.concatenate(svgTransform(element.getAttribute("transform")));
					}
					drawChildren(element, inner, clipPath(element, inner, clip), fill(element, fill), viewportWidth, viewportHeight);
					break;
				}
				case "rect":
				case "path":
				{
					Rectangle2D bounds = name.equals("rect")
						? new Rectangle2D.Double(number(element, "x"), number(element, "y"), number(element, "width"), number(element, "height"))
						: pathBounds(element.getAttribute("d"));
					String color = fill(element, fill);
					boolean black = isColor(color, 0, 0, 0);
					boolean red = isColor(color, 255, 0, 0);
					if (black || red)
					{
						Rectangle2D shown = ImageGrid.clip(transform.createTransformedShape(bounds).getBounds2D(), clipPath(element, transform, clip));
						observation.addFill(shown, red);
					}
					break;
				}
				case "defs":
				case "clipPath":
				case "title":
				case "desc":
					break;
				default:
					throw new IllegalArgumentException("unexpected svg element " + name);
			}
		}

		private Rectangle2D clipPath(Element element, AffineTransform transform, Rectangle2D clip)
		{
			String reference = element.getAttribute("clip-path");
			if (reference.isEmpty())
			{
				return clip;
			}
			Matcher url = Pattern.compile("^url\\(#([^)]*)\\)$").matcher(reference);
			Assert.assertTrue(url.matches(), "clip-path " + reference);
			Element clipPath = ids.get(url.group(1));
			Assert.assertNotNull(clipPath, "clip path " + reference);
			Rectangle2D bounds = null;
			for (Element shape : HtmlImageGridTest.children(clipPath))
			{
				Rectangle2D shapeBounds = shape.getTagName().equals("rect")
					? new Rectangle2D.Double(number(shape, "x"), number(shape, "y"), number(shape, "width"), number(shape, "height"))
					: pathBounds(shape.getAttribute("d"));
				bounds = bounds == null ? shapeBounds : bounds.createUnion(shapeBounds);
			}
			Rectangle2D clipped = ImageGrid.clip(transform.createTransformedShape(bounds).getBounds2D(), clip);
			// everything is clipped away: an empty clip far off the page, which nothing overlaps
			return clipped == null ? new Rectangle2D.Double(-1e9, -1e9, 0, 0) : clipped;
		}
	}

	private static String fill(Element element, String inherited)
	{
		String fill = style(element.getAttribute("style")).get("fill");
		if (fill == null && element.hasAttribute("fill"))
		{
			fill = element.getAttribute("fill");
		}
		return fill == null ? inherited : fill;
	}

	private static boolean isColor(String color, int r, int g, int b)
	{
		int[] rgb;
		String c = color.trim().toLowerCase();
		if (c.equals("black"))
		{
			rgb = new int[]{0, 0, 0};
		}
		else if (c.equals("red"))
		{
			rgb = new int[]{255, 0, 0};
		}
		else if (c.matches("#[0-9a-f]{6}"))
		{
			rgb = new int[]{Integer.parseInt(c.substring(1, 3), 16), Integer.parseInt(c.substring(3, 5), 16), Integer.parseInt(c.substring(5, 7), 16)};
		}
		else if (c.matches("#[0-9a-f]{3}"))
		{
			rgb = new int[]{17 * Integer.parseInt(c.substring(1, 2), 16), 17 * Integer.parseInt(c.substring(2, 3), 16), 17 * Integer.parseInt(c.substring(3, 4), 16)};
		}
		else if (c.startsWith("rgb("))
		{
			double[] values = numbers(c.substring(4, c.length() - 1));
			rgb = new int[]{(int) values[0], (int) values[1], (int) values[2]};
		}
		else
		{
			return false;
		}
		return rgb[0] == r && rgb[1] == g && rgb[2] == b;
	}

	private static AffineTransform svgTransform(String value)
	{
		AffineTransform transform = new AffineTransform();
		Matcher function = Pattern.compile("(\\w+)\\(([^)]*)\\)").matcher(value);
		while (function.find())
		{
			double[] a = numbers(function.group(2));
			switch (function.group(1))
			{
				case "translate":
					transform.translate(a[0], a.length > 1 ? a[1] : 0);
					break;
				case "scale":
					transform.scale(a[0], a.length > 1 ? a[1] : a[0]);
					break;
				case "rotate":
					if (a.length == 3)
					{
						transform.rotate(Math.toRadians(a[0]), a[1], a[2]);
					}
					else
					{
						transform.rotate(Math.toRadians(a[0]));
					}
					break;
				case "matrix":
					transform.concatenate(new AffineTransform(a[0], a[1], a[2], a[3], a[4], a[5]));
					break;
				default:
					throw new IllegalArgumentException("svg transform " + value);
			}
		}
		return transform;
	}

	/**
	 * The bounds of a path's points, curve control points included: the symbol's paths are rectangles.
	 */
	private static Rectangle2D pathBounds(String d)
	{
		Matcher token = Pattern.compile("([MmLlHhVvCcSsQqTtZz])|(-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE]-?\\d+)?)").matcher(d);
		List<Object> tokens = new ArrayList<>();
		while (token.find())
		{
			tokens.add(token.group(1) != null ? (Object) token.group(1).charAt(0) : (Object) Double.parseDouble(token.group(2)));
		}
		Rectangle2D bounds = null;
		Point2D.Double current = new Point2D.Double();
		Point2D.Double start = new Point2D.Double();
		char command = 'M';
		int i = 0;
		while (i < tokens.size())
		{
			if (tokens.get(i) instanceof Character)
			{
				command = (Character) tokens.get(i++);
				if (command == 'Z' || command == 'z')
				{
					current.setLocation(start);
				}
				continue;
			}
			boolean relative = Character.isLowerCase(command);
			char c = Character.toUpperCase(command);
			int count = c == 'H' || c == 'V' ? 1 : c == 'C' ? 6 : c == 'S' || c == 'Q' ? 4 : 2;
			double[] a = new double[count];
			for (int k = 0; k < count; k++)
			{
				a[k] = (Double) tokens.get(i++);
			}
			for (int k = 0; k + 1 < count || (count == 1 && k == 0); k += 2)
			{
				double px;
				double py;
				if (c == 'H')
				{
					px = relative ? current.x + a[0] : a[0];
					py = current.y;
				}
				else if (c == 'V')
				{
					px = current.x;
					py = relative ? current.y + a[0] : a[0];
				}
				else
				{
					px = relative ? current.x + a[k] : a[k];
					py = relative ? current.y + a[k + 1] : a[k + 1];
				}
				bounds = bounds == null ? new Rectangle2D.Double(px, py, 0, 0) : bounds.createUnion(new Rectangle2D.Double(px, py, 0, 0));
				if (k + 2 >= count)
				{
					current.setLocation(px, py);
				}
				if (count == 1)
				{
					break;
				}
			}
			if (c == 'M')
			{
				start.setLocation(current);
				// further coordinate pairs after a move are lines
				command = relative ? 'l' : 'L';
			}
		}
		return bounds;
	}

	/**
	 * An element's start tag, and its content up to its matching end tag.
	 */
	private static class Tag
	{
		final String name;
		final Map<String, String> attributes;
		final int contentStart;

		Tag(String name, Map<String, String> attributes, int contentStart)
		{
			this.name = name;
			this.attributes = attributes;
			this.contentStart = contentStart;
		}

		static Tag first(String markup)
		{
			Matcher start = START_TAG.matcher(markup);
			if (!start.find())
			{
				throw new IllegalArgumentException("unexpected markup: " + abbreviate(markup));
			}
			return new Tag(start.group(1), attributes(start.group(2)), start.end());
		}

		/**
		 * The content up to this element's end tag, which is the last one in the markup: each box holds one element.
		 */
		String inner(String markup)
		{
			String end = "</" + name + ">";
			Assert.assertTrue(markup.trim().endsWith(end), "markup not ending with " + end + ": " + abbreviate(markup));
			return markup.substring(contentStart, markup.lastIndexOf(end)).trim();
		}
	}

	private static Element svgDocument(String markup)
	{
		String svg = markup.substring(0, markup.lastIndexOf("</svg>") + "</svg>".length());
		// an HTML parser ignores XML declarations and doctypes in the page body, as svg data may hold them
		svg = svg.replaceAll("<\\?xml[^>]*\\?>", "").replaceAll("<!DOCTYPE[^>\\[]*(\\[[^\\]]*\\])?\\s*>", "");
		try
		{
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			DocumentBuilder builder = factory.newDocumentBuilder();
			return builder.parse(new InputSource(new StringReader(svg))).getDocumentElement();
		}
		catch (ParserConfigurationException | SAXException | IOException e)
		{
			throw new IllegalArgumentException("svg not well-formed: " + e.getMessage());
		}
	}

	private static List<Element> children(Element parent)
	{
		List<Element> children = new ArrayList<>();
		for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
		{
			if (node instanceof Element)
			{
				children.add((Element) node);
			}
		}
		return children;
	}

	private static BufferedImage raster(String source)
	{
		Matcher data = Pattern.compile("^data:image/[\\w+]+;base64,(.*)$", Pattern.DOTALL).matcher(source);
		Assert.assertTrue(data.matches(), "not an embedded image: " + abbreviate(source));
		try
		{
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(Base64Util.decode(data.group(1))));
			Assert.assertNotNull(image, "unreadable image");
			return image;
		}
		catch (IOException e)
		{
			throw new IllegalArgumentException(e);
		}
	}

	private static Map<String, String> attributes(String tag)
	{
		Map<String, String> attributes = new LinkedHashMap<>();
		Matcher attribute = ATTRIBUTE.matcher(tag);
		while (attribute.find())
		{
			attributes.put(attribute.group(1), attribute.group(2));
		}
		return attributes;
	}

	private static Map<String, String> style(String style)
	{
		Map<String, String> properties = new LinkedHashMap<>();
		if (style != null)
		{
			// a url may hold a semicolon, as data urls do
			Matcher property = Pattern.compile("([\\w-]+)\\s*:\\s*((?:url\\('[^']*'\\)|[^;])*)").matcher(style);
			while (property.find())
			{
				properties.put(property.group(1), property.group(2).trim());
			}
		}
		return properties;
	}

	private static void expect(Map<String, String> style, String property, String value)
	{
		if (!value.equals(style.get(property)))
		{
			throw new IllegalArgumentException(property + ": " + style.get(property) + ", expected " + value);
		}
	}

	private static double factor(String value, String start, String middle, String end)
	{
		if (value == null || value.equals(start))
		{
			return 0;
		}
		if (value.equals(middle))
		{
			return 0.5;
		}
		if (value.equals(end))
		{
			return 1;
		}
		throw new IllegalArgumentException("alignment " + value);
	}

	private static double angle(String transform)
	{
		Matcher rotate = Pattern.compile("^rotate\\((-?[\\d.]+)deg\\)$").matcher(transform == null ? "" : transform);
		if (!rotate.matches())
		{
			throw new IllegalArgumentException("transform " + transform);
		}
		return Double.parseDouble(rotate.group(1));
	}

	private static double borderWidth(String border)
	{
		if (border == null)
		{
			return 0;
		}
		return length(border.split("\\s+")[0]);
	}

	private static double length(String value)
	{
		Matcher length = LENGTH.matcher(value == null ? "" : value.trim());
		if (!length.matches())
		{
			throw new IllegalArgumentException("length " + value);
		}
		return Double.parseDouble(length.group(1));
	}

	/**
	 * A length, a percentage of the given length, or the given length when missing.
	 */
	private static double length(String value, double whole)
	{
		if (value == null || value.isEmpty())
		{
			return whole;
		}
		if (value.endsWith("%"))
		{
			return whole * Double.parseDouble(value.substring(0, value.length() - 1)) / 100;
		}
		return length(value);
	}

	private static double number(Element element, String attribute)
	{
		return length(element.getAttribute(attribute), 0);
	}

	private static double[] numbers(String value)
	{
		String[] parts = value.trim().split("[\\s,]+");
		double[] numbers = new double[parts.length];
		for (int i = 0; i < parts.length; i++)
		{
			numbers[i] = Double.parseDouble(parts[i]);
		}
		return numbers;
	}

	private static String abbreviate(String text)
	{
		String flat = text.replaceAll("base64,[A-Za-z0-9+/=]+", "base64,...").replaceAll("\\s+", " ");
		return flat.length() > 300 ? flat.substring(0, 300) + "..." : flat;
	}
}
