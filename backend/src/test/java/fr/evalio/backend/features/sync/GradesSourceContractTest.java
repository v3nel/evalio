package fr.evalio.backend.features.sync;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** {@link GradesSource} ne parle que le langage du domaine Evalio : aucune classe ScoDoc, même en profondeur. */
class GradesSourceContractTest {

	@Test
	void gradesSourceReferencesNoScodocClass() {
		Set<Class<?>> reachable = new LinkedHashSet<>();
		for (Method method : GradesSource.class.getDeclaredMethods()) {
			collect(method.getGenericReturnType(), reachable);
			Arrays.stream(method.getGenericParameterTypes()).forEach(type -> collect(type, reachable));
		}

		assertThat(reachable).isNotEmpty()
			.allSatisfy(type -> assertThat(type.getName()).doesNotContainIgnoringCase("scodoc"));
		assertThat(reachable).filteredOn(type -> type.getName().startsWith("fr.evalio"))
			.allSatisfy(type -> assertThat(type.getPackageName())
				.isIn("fr.evalio.backend.features.sync.source", "fr.evalio.backend.features.catalog",
						"fr.evalio.backend.features.grades"));
	}

	private static void collect(Type type, Set<Class<?>> reachable) {
		if (type instanceof ParameterizedType parameterized) {
			collect(parameterized.getRawType(), reachable);
			Arrays.stream(parameterized.getActualTypeArguments()).forEach(arg -> collect(arg, reachable));
		}
		else if (type instanceof Class<?> clazz && reachable.add(clazz) && clazz.isRecord()) {
			for (RecordComponent component : clazz.getRecordComponents()) {
				collect(component.getGenericType(), reachable);
			}
		}
	}

}
