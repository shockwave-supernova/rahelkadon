package org.joinmastodon.android.api.gson;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.EnumSet;

public class SafeEnumSetTypeAdapterFactory implements TypeAdapterFactory{
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Override
	public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> typeToken){
		Class<? super T> rawType=typeToken.getRawType();
		if(!EnumSet.class.isAssignableFrom(rawType))
			return null;

		Type type=typeToken.getType();
		if(!(type instanceof ParameterizedType pt))
			return null;

		Type[] typeArgs=pt.getActualTypeArguments();
		if(typeArgs.length!=1 || !(typeArgs[0] instanceof Class<?> elemClass) || !elemClass.isEnum())
			return null;

		TypeAdapter<?> elementAdapter=gson.getAdapter(TypeToken.get(elemClass));
		return (TypeAdapter<T>) new Adapter(elemClass, elementAdapter);
	}

	private static final class Adapter<E extends Enum<E>> extends TypeAdapter<EnumSet<E>>{
		private final Class<E> elementType;
		private final TypeAdapter<E> elementAdapter;

		Adapter(Class<E> elementType, TypeAdapter<E> elementAdapter){
			this.elementType=elementType;
			this.elementAdapter=elementAdapter;
		}

		@Override
		public void write(JsonWriter out, EnumSet<E> value) throws IOException{
			if(value==null){
				out.nullValue();
				return;
			}
			out.beginArray();
			for(E element : value){
				elementAdapter.write(out, element);
			}
			out.endArray();
		}

		@Override
		public EnumSet<E> read(JsonReader in) throws IOException{
			if(in.peek()==JsonToken.NULL){
				in.nextNull();
				return EnumSet.noneOf(elementType);
			}
			EnumSet<E> result=EnumSet.noneOf(elementType);
			if(in.peek()!=JsonToken.BEGIN_ARRAY){
				in.skipValue();
				return result;
			}
			in.beginArray();
			while(in.hasNext()){
				E element=elementAdapter.read(in);
				if(element!=null)
					result.add(element);
			}
			in.endArray();
			return result;
		}
	}
}
