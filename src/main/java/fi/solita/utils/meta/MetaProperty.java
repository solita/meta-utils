package fi.solita.utils.meta;

import java.util.function.Function;

public interface MetaProperty<T,R> extends MetaField<T,R> {
    public Function<R,Void> setter(T $s);
}
