package fr.evalio.backend.config;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.Schema;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;

/**
 * Dit à OpenAPI ce que dit déjà le code : les DTO sont des {@code record} dont les champs sont <strong>toujours</strong>
 * présents dans le JSON (pas de {@code @JsonInclude(NON_NULL)}), et ceux annotés {@code @Nullable} valent {@code null}
 * quand la donnée manque. Sans ce convertisseur, springdoc marque tous les champs « optionnels » et non nuls : le client
 * généré (ou le front) ne saurait pas distinguer {@code string} de {@code string | null}.
 *
 * <p>
 * Ne touche que les {@code record}. Un champ {@code @Nullable} devient {@code ["<type>", "null"]} (OpenAPI 3.1) et
 * sort de {@code required}.
 */
@Component
class NullabilityModelConverter implements ModelConverter {

	@Override
	public @Nullable Schema<?> resolve(AnnotatedType type, ModelConverterContext context,
			Iterator<ModelConverter> chain) {
		Schema<?> resolved = chain.hasNext() ? chain.next().resolve(type, context, chain) : null;
		Class<?> recordClass = (resolved == null) ? null : recordClassOf(type);
		if (resolved == null || recordClass == null) {
			return resolved;
		}
		Schema<?> model = resolved.get$ref() == null ? resolved : context.getDefinedModels().get(refName(resolved));
		if (model != null && model.getProperties() != null) {
			apply(recordClass, model);
		}
		return resolved;
	}

	private static @Nullable Class<?> recordClassOf(AnnotatedType type) {
		Type t = type.getType();
		Class<?> raw = switch (t) {
			case Class<?> c -> c;
			case JavaType jt -> jt.getRawClass();
			case ParameterizedType p when p.getRawType() instanceof Class<?> c -> c;
			case null, default -> null;
		};
		return (raw != null && raw.isRecord()) ? raw : null;
	}

	private static String refName(Schema<?> ref) {
		String value = ref.get$ref();
		return value.substring(value.lastIndexOf('/') + 1);
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static void apply(Class<?> recordClass, Schema<?> model) {
		Map<String, Schema> properties = model.getProperties();
		List<String> required = new ArrayList<>();
		for (RecordComponent component : recordClass.getRecordComponents()) {
			JsonProperty json = component.getAccessor().getAnnotation(JsonProperty.class);
			String name = (json != null && !json.value().isEmpty()) ? json.value() : component.getName();
			Schema property = properties.get(name);
			if (property == null) {
				continue;
			}
			if (component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
				properties.put(name, nullable(property));
			}
			else {
				required.add(name);
			}
		}
		model.setRequired(required);
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static Schema nullable(Schema property) {
		if (property.get$ref() != null) {
			Schema wrapper = new Schema();
			Schema nullType = new Schema();
			nullType.addType("null");
			wrapper.addAnyOfItem(property);
			wrapper.addAnyOfItem(nullType);
			return wrapper;
		}
		// Sans type (« n'importe quel JSON »), null est déjà permis.
		if (property.getTypes() != null && !property.getTypes().isEmpty()) {
			property.addType("null");
		}
		return property;
	}

}
