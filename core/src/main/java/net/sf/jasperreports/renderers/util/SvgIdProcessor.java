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
package net.sf.jasperreports.renderers.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;


/**
 * Gives the ids of an SVG document a prefix, and the references to them too, so that several SVG documents
 * can be written inline in one HTML page. All inline SVGs of a page share the page's ids, so without it
 * a reference such as <code>url(#clipPath1)</code>, which Batik writes in every SVG it generates,
 * would resolve to the first element of the page with that id, whichever SVG it is in.
 * <p>
 * References are the <code>href</code> and <code>xlink:href</code> attributes that point to an element
 * of the document (<code>#id</code>), <code>url(#id)</code> in any attribute value, inline style included,
 * and, in <code>style</code> elements, <code>url(#id)</code> and <code>#id</code> selectors.
 * A reference to an id the document does not have is left as it is.
 * 
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 * @see RendererUtil#parseSvg(byte[])
 */
public class SvgIdProcessor
{
	private static final String SVG_ELEMENT_style = "style";
	private static final String SVG_ATTRIBUTE_id = "id";
	private static final String SVG_ATTRIBUTE_href = "href";
	private static final String XLINK_NAMESPACE = "http://www.w3.org/1999/xlink";
	
	private static final Pattern URL_REFERENCE = Pattern.compile("url\\(\\s*(['\"]?)#([^'\"\\s)]+)\\1\\s*\\)");
	private static final Pattern ID_SELECTOR = Pattern.compile("#([-\\w\\u00A0-\\uFFFF]+)");
	
	private final String idPrefix;
	
	/**
	 * @param idPrefix the prefix of the ids, which must make them unique in the page the document is written inline in
	 */
	public SvgIdProcessor(String idPrefix)
	{
		this.idPrefix = idPrefix;
	}
	
	/**
	 * Adds the prefix to the ids of the document, such as one from {@link RendererUtil#parseSvg(byte[])},
	 * and to the references to them, in place.
	 */
	public void process(Document document)
	{
		// the whole document, in document order, the root element included; copied out of the live node list,
		// whose position cache every attribute change below would reset, making each item() a new scan
		NodeList elementNodes = document.getElementsByTagName("*");
		List<Element> elements = new ArrayList<>(elementNodes.getLength());
		for (int i = 0; i < elementNodes.getLength(); i++)
		{
			elements.add((Element)elementNodes.item(i));
		}

		Map<String, String> newIds = new HashMap<>();
		for (Element element : elements)
		{
			if (element.hasAttribute(SVG_ATTRIBUTE_id))
			{
				String id = element.getAttribute(SVG_ATTRIBUTE_id);
				String newId = idPrefix + id;
				element.setAttribute(SVG_ATTRIBUTE_id, newId);
				newIds.put(id, newId);
			}
		}

		for (Element element : elements)
		{
			NamedNodeMap attributes = element.getAttributes();
			for (int j = 0; j < attributes.getLength(); j++)
			{
				Attr attribute = (Attr)attributes.item(j);
				String value = attribute.getValue();
				String newValue;
				if (isHref(attribute))
				{
					String id = value.trim().startsWith("#") ? value.trim().substring(1) : null;
					newValue = newIds.containsKey(id) ? "#" + newIds.get(id) : value;
				}
				else
				{
					newValue = replaceUrlReferences(value, newIds);
				}
				attribute.setValue(newValue);
			}
			
			if (SVG_ELEMENT_style.equals(element.getLocalName()))
			{
				// the text of the style sheet, CDATA sections included, which are kept as they are
				NodeList children = element.getChildNodes();
				for (int j = 0; j < children.getLength(); j++)
				{
					Node child = children.item(j);
					if (child instanceof Text)
					{
						Text text = (Text)child;
						text.setData(replaceStyleSheetReferences(text.getData(), newIds));
					}
				}
			}
		}
	}

	
	private static boolean isHref(Attr attribute)
	{
		String namespace = attribute.getNamespaceURI();
		return 
			SVG_ATTRIBUTE_href.equals(attribute.getLocalName())
			&& (namespace == null || XLINK_NAMESPACE.equals(namespace));
	}

	
	private static String replaceUrlReferences(String value, Map<String, String> newIds)
	{
		return replace(URL_REFERENCE, 2, value, newIds);
	}

	
	/**
	 * Replaces the references in a style sheet. A <code>#name</code> is an id selector in the text before a <code>{</code>,
	 * and a color in a declaration, the text before a <code>;</code> or a <code>}</code>, so only the former is replaced.
	 * Comments and strings are skipped when looking for these delimiters, as they can hold them.
	 */
	private static String replaceStyleSheetReferences(String styleSheet, Map<String, String> newIds)
	{
		StringBuilder sb = new StringBuilder();
		
		int start = 0;
		int i = 0;
		while (i < styleSheet.length())
		{
			char c = styleSheet.charAt(i);
			if (c == '/' && styleSheet.startsWith("*", i + 1))
			{
				int end = styleSheet.indexOf("*/", i + 2);
				i = end < 0 ? styleSheet.length() : end + 2;
			}
			else if (c == '"' || c == '\'')
			{
				i++;
				while (i < styleSheet.length() && styleSheet.charAt(i) != c)
				{
					// an escaped character, the quote included, does not end the string
					i += styleSheet.charAt(i) == '\\' ? 2 : 1;
				}
				i++;
			}
			else if (c == '\\')
			{
				i += 2;
			}
			else if (c == '{' || c == ';' || c == '}')
			{
				String part = replaceUrlReferences(styleSheet.substring(start, i), newIds);
				sb.append(c == '{' ? replace(ID_SELECTOR, 1, part, newIds) : part);
				sb.append(c);
				i++;
				start = i;
			}
			else
			{
				i++;
			}
		}
		sb.append(replaceUrlReferences(styleSheet.substring(Math.min(start, styleSheet.length())), newIds));
		
		return sb.toString();
	}

	
	/**
	 * Replaces the given group of each match of the pattern by its new id, if it is one of the document's ids.
	 */
	private static String replace(Pattern pattern, int idGroup, String value, Map<String, String> newIds)
	{
		Matcher matcher = pattern.matcher(value);
		StringBuffer sb = new StringBuffer();
		while (matcher.find())
		{
			String newId = newIds.get(matcher.group(idGroup));
			String replacement = 
				newId == null
				? matcher.group()
				: value.substring(matcher.start(), matcher.start(idGroup)) + newId + value.substring(matcher.end(idGroup), matcher.end());
			matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(sb);
		return sb.toString();
	}
}
