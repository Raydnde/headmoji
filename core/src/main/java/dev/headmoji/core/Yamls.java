package dev.headmoji.core;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.resolver.Resolver;

final class Yamls {
	private Yamls() {
	}

	/** Every value comes back as text: an emoji called yes, no, on or 100 keeps its name. */
	static Object load(String yaml) {
		LoaderOptions options = new LoaderOptions();
		options.setMaxAliasesForCollections(10);
		DumperOptions unused = new DumperOptions();
		return new Yaml(new SafeConstructor(options), new Representer(unused), unused, options, new Resolver() {
			@Override
			protected void addImplicitResolvers() {
			}
		}).load(yaml);
	}

	static String dump(Object value) {
		DumperOptions options = new DumperOptions();
		options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
		options.setWidth(200);
		return new Yaml(new Representer(options), options).dump(value);
	}
}
