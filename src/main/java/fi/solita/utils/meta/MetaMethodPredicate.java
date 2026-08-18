package fi.solita.utils.meta;

import java.lang.reflect.Method;
import java.util.function.Predicate;

public abstract class MetaMethodPredicate<T> implements Predicate<T>, MetaMethod<T, Boolean> {
    private transient Method $r;
    private final Class<?> clazz;
    private final String name;
    private final Class<?>[] argClasses;
    
    public MetaMethodPredicate(Class<?> clazz, String name, Class<?>... argClasses) {
        this.clazz = clazz;
        this.name = name;
        this.argClasses = argClasses;
    }
    
    @Override
    public final Method getMember() {
        if ($r == null) {
            $r = MetaMethods.doGetMember(clazz, name, argClasses);
        }
        return $r;
    }
    
    public final String getName() {
        return name;
    }
    
    @Override
    public Boolean apply(T t) {
        return test(t);
    }
    
    @Override
    public final String toString() {
        return MetaMethods.doToString(clazz, name);
    }
}