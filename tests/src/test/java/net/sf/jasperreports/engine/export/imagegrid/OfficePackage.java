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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * The parts of a zipped OOXML or ODF document, and the XML helpers the readers share.
 */
final class OfficePackage
{
	static final String DRAWINGML = "http://schemas.openxmlformats.org/drawingml/2006/main";
	static final String RELATIONSHIPS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
	private static final String PACKAGE_RELATIONSHIPS = "http://schemas.openxmlformats.org/package/2006/relationships";

	private final Map<String, byte[]> parts = new HashMap<>();

	OfficePackage(byte[] zipped) throws IOException
	{
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipped)))
		{
			ZipEntry entry;
			byte[] buffer = new byte[8192];
			while ((entry = zip.getNextEntry()) != null)
			{
				ByteArrayOutputStream part = new ByteArrayOutputStream();
				int read;
				while ((read = zip.read(buffer)) > 0)
				{
					part.write(buffer, 0, read);
				}
				parts.put(entry.getName(), part.toByteArray());
			}
		}
	}

	boolean has(String name)
	{
		return parts.containsKey(name);
	}

	byte[] get(String name)
	{
		byte[] part = parts.get(name);
		if (part == null)
		{
			throw new IllegalArgumentException("no part " + name);
		}
		return part;
	}

	Element xml(String name)
	{
		return parse(get(name), name);
	}

	/**
	 * The targets of an OOXML part's relationships by id, as part names.
	 */
	Map<String, String> relationships(String partName)
	{
		int slash = partName.lastIndexOf('/');
		String relsName = partName.substring(0, slash + 1) + "_rels/" + partName.substring(slash + 1) + ".rels";
		Map<String, String> targets = new HashMap<>();
		if (!has(relsName))
		{
			return targets;
		}
		URI base = URI.create("/" + partName);
		for (Element relationship : descendants(xml(relsName), PACKAGE_RELATIONSHIPS, "Relationship"))
		{
			String target = relationship.getAttribute("Target");
			if (!"External".equals(relationship.getAttribute("TargetMode")))
			{
				target = base.resolve(target).getPath().substring(1);
			}
			targets.put(relationship.getAttribute("Id"), target);
		}
		return targets;
	}

	static Element parse(byte[] xml, String name)
	{
		try
		{
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(true);
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
		}
		catch (ParserConfigurationException | SAXException | IOException e)
		{
			throw new IllegalArgumentException(name + " not well-formed: " + e.getMessage());
		}
	}

	static List<Element> descendants(Element parent, String namespace, String localName)
	{
		List<Element> elements = new ArrayList<>();
		NodeList nodes = parent.getElementsByTagNameNS(namespace, localName);
		for (int i = 0; i < nodes.getLength(); i++)
		{
			elements.add((Element) nodes.item(i));
		}
		return elements;
	}

	/**
	 * The one descendant with the name, or null when there is none; more than one is an error.
	 */
	static Element descendant(Element parent, String namespace, String localName)
	{
		List<Element> elements = descendants(parent, namespace, localName);
		if (elements.size() > 1)
		{
			throw new IllegalArgumentException(elements.size() + " " + localName + " elements in " + parent.getLocalName());
		}
		return elements.isEmpty() ? null : elements.get(0);
	}

	static Element requiredDescendant(Element parent, String namespace, String localName)
	{
		Element element = descendant(parent, namespace, localName);
		if (element == null)
		{
			throw new IllegalArgumentException("no " + localName + " in " + parent.getLocalName());
		}
		return element;
	}

	static List<Element> children(Element parent, String namespace, String localName)
	{
		List<Element> children = new ArrayList<>();
		for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
		{
			if (node instanceof Element && namespace.equals(node.getNamespaceURI()) && localName.equals(node.getLocalName()))
			{
				children.add((Element) node);
			}
		}
		return children;
	}

	/**
	 * A numeric attribute; an absent one is the default.
	 */
	static double number(Element element, String name, double defaultValue)
	{
		String value = element.getAttribute(name);
		return value.isEmpty() ? defaultValue : Double.parseDouble(value);
	}

	/**
	 * A side of a DrawingML a:srcRect or a:fillRect as a fraction of the picture, from its 1/100000 units; an absent
	 * rectangle or side is 0.
	 */
	static double crop(Element rect, String side)
	{
		return rect == null ? 0 : number(rect, side, 0) / 100000;
	}

	static double requiredNumber(Element element, String name)
	{
		String value = element.getAttribute(name);
		if (value.isEmpty())
		{
			throw new IllegalArgumentException("no " + name + " on " + element.getLocalName());
		}
		return Double.parseDouble(value);
	}
}
