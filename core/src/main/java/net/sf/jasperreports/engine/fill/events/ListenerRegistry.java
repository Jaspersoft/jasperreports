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
package net.sf.jasperreports.engine.fill.events;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.sf.jasperreports.util.CachingSupplier;

/**
 * 
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public class ListenerRegistry<T>
{

	private final List<RegisteredListener<T>> listeners;
	
	// the listeners that support each event type, events can be triggered from several threads (e.g. subreports)
	private final Map<Class<?>, List<RegisteredListener<T>>> eventTypeListeners;
	
	public ListenerRegistry(List<RegisteredListener<T>> listeners)
	{
		this.listeners = listeners;
		this.eventTypeListeners = new ConcurrentHashMap<>();
	}

	public <E extends T> void triggerEvent(Class<E> eventType, Supplier<E> eventSupplier)
	{
		// get() first to avoid creating the mapping function on every event, computeIfAbsent only on a miss
		List<RegisteredListener<T>> typeListeners = eventTypeListeners.get(eventType);
		if (typeListeners == null)
		{
			typeListeners = eventTypeListeners.computeIfAbsent(eventType, this::supportingListeners);
		}
		if (typeListeners.isEmpty())
		{
			return;
		}
		
		Supplier<E> supplier = CachingSupplier.wrap(eventSupplier);
		for (RegisteredListener<T> registeredListener : typeListeners)
		{
			registeredListener.notifyListener(supplier.get());
		}
	}

	protected List<RegisteredListener<T>> supportingListeners(Class<?> eventType)
	{
		return listeners.stream().filter(registeredListener -> registeredListener.supports(eventType))
				.collect(Collectors.toList());
	}

}
