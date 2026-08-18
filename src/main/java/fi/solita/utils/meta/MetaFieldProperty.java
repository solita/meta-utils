package fi.solita.utils.meta;

import java.lang.reflect.Field;
import java.util.function.Function;

import fi.solita.utils.meta.generators.Content;

public abstract class MetaFieldProperty<T, R> implements Function<T,R>, MetaField<T, R>, MetaProperty<T, R> {
    private transient Field $r;
    private final Class<?> clazz;
    private final String name;
    
    public MetaFieldProperty(Class<?> clazz, String name) {
        this.clazz = clazz;
        this.name = name;
    }
    
    @Override
    public final Field getMember() {
        if ($r == null) {
            try {
                Field f = (Field)(Object)clazz.getDeclaredField(name);
                f.setAccessible(true);
                $r = f;
            } catch (Throwable $e) {
                throw Content.wrap($e);
            }
        }
        return $r;
    }
    
    public final String getName() {
        return name;
    }
    
    @Override
    public final String toString() {
        return clazz.getSimpleName() + "." + name;
    }
}