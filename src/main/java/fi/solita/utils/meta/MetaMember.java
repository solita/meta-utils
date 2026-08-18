package fi.solita.utils.meta;

import java.io.Serializable;
import java.lang.reflect.AccessibleObject;
import java.util.function.Function;

public interface MetaMember<T, R> extends Function<T, R>, Serializable {
    AccessibleObject getMember();
}
