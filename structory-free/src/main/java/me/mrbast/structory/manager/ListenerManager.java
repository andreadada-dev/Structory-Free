package me.mrbast.structory.manager;

import me.mrbast.structory.event.Listener;
import me.mrbast.structory.event.StructureEvent;
import me.mrbast.structory.event.StructureEventHandler;
import me.mrbast.structory.event.StructureEventPriority;
import me.mrbast.structory.option.Option;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public class ListenerManager {

    public static class Caller {
        private final Method method;
        private final Object target;

        public Caller(Method method, Object target) {
            this.method = method;
            this.target = target;
            this.method.setAccessible(true);
        }

        public void call(StructureEvent event) throws InvocationTargetException, IllegalAccessException {
            method.invoke(target, event);
        }

        public boolean targets(Object listener) {
            return target == listener;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Caller)) return false;
            Caller caller = (Caller) other;
            return method.equals(caller.method) && target == caller.target;
        }

        @Override
        public int hashCode() {
            return 31 * method.hashCode() + System.identityHashCode(target);
        }
    }

    private final Map<Class<? extends StructureEvent>, TreeMap<StructureEventPriority, Set<Caller>>> prioritizedListeners = new HashMap<>();
    private final Map<Class<? extends StructureEvent>, List<Caller>> dispatch=new java.util.concurrent.ConcurrentHashMap<>();

    private static final ListenerManager instance = new ListenerManager();

    public static ListenerManager getInstance() {
        return instance;
    }

    public synchronized void clear() {
        prioritizedListeners.clear();
        dispatch.clear();
    }

    private synchronized List<Caller> compile(Class<? extends StructureEvent> type){
        List<Caller> cached=dispatch.get(type);if(cached!=null)return cached;
        List<Class<?>> hierarchy=new ArrayList<>();
        for(Class<?> c=type;c!=null&&StructureEvent.class.isAssignableFrom(c);c=c.getSuperclass())hierarchy.add(c);
        List<Caller> callers=new ArrayList<>();
        for(int i=hierarchy.size()-1;i>=0;i--){
            var handlers=prioritizedListeners.get(hierarchy.get(i));if(handlers!=null)handlers.values().forEach(callers::addAll);
        }
        List<Caller> compiled=List.copyOf(callers);dispatch.put(type,compiled);return compiled;
    }

    public void call(StructureEvent event){
        List<Caller> callers=dispatch.get(event.getClass());
        if(callers==null)callers=compile(event.getClass());
        for(Caller caller:callers)try{caller.call(event);}
        catch(InvocationTargetException|IllegalAccessException e){throw new RuntimeException(e);}
    }

    /**
     * Supports both modern handlers declared directly on the option and the legacy
     * pattern where an Option owns one or more fields implementing Listener.
     */
    public void subscribe(Option option) {
        subscribeAnnotatedMethods(option);
        subscribeListenerFields(option);
    }

    public void subscribe(Listener listener) {
        subscribeAnnotatedMethods(listener);
    }

    /**
     * Registers annotated handlers on arbitrary addon/listener objects.
     */
    public void subscribe(Object listener) {
        subscribeAnnotatedMethods(listener);
    }

    /**
     * Removes every handler whose target is this exact listener instance.
     */
    public synchronized void unsubscribe(Object listener) {
        if (listener == null) return;

        dispatch.clear();
        prioritizedListeners.entrySet().removeIf(eventEntry -> {
            TreeMap<StructureEventPriority, Set<Caller>> priorities = eventEntry.getValue();
            priorities.entrySet().removeIf(priorityEntry -> {
                priorityEntry.getValue().removeIf(caller -> caller.targets(listener));
                return priorityEntry.getValue().isEmpty();
            });
            return priorities.isEmpty();
        });
    }

    private void subscribeListenerFields(Object owner) {
        for (Field field : owner.getClass().getDeclaredFields()) {
            if (!Listener.class.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            try {
                Object value = field.get(owner);
                if (value instanceof Listener) subscribe((Listener) value);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void subscribeAnnotatedMethods(Object target) {
        if (target == null) return;
        for (Method method : target.getClass().getDeclaredMethods()) {
            if (!method.isAnnotationPresent(StructureEventHandler.class)) continue;

            Class<?>[] paramTypes = method.getParameterTypes();
            if (paramTypes.length != 1 || !StructureEvent.class.isAssignableFrom(paramTypes[0])) continue;

            StructureEventHandler annotation = method.getAnnotation(StructureEventHandler.class);
            register(method, target, annotation.priority(), (Class<? extends StructureEvent>) paramTypes[0]);
        }
    }

    private synchronized void register(Method method, Object target, StructureEventPriority priority,
                                       Class<? extends StructureEvent> clazz) {
        Map<StructureEventPriority, Set<Caller>> map = prioritizedListeners.computeIfAbsent(
                clazz, ignored -> new TreeMap<>(Comparator.comparingInt(StructureEventPriority::ordinal)));
        map.computeIfAbsent(priority, ignored -> new LinkedHashSet<>()).add(new Caller(method, target));
        dispatch.clear();
    }

}
