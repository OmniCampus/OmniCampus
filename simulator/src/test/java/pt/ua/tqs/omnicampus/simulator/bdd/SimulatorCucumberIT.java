package pt.ua.tqs.omnicampus.simulator.bdd;

import static io.cucumber.junit.platform.engine.Constants.FILTER_TAGS_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

@Suite
@IncludeEngines("cucumber")
@SelectPackages("pt.ua.tqs.omnicampus.simulator.bdd")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "pt.ua.tqs.omnicampus.simulator.bdd")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME, value = "pretty, json:target/cucumber-reports/simulator.json")
@ConfigurationParameter(key = FILTER_TAGS_PROPERTY_NAME, value = "not @manual")
public class SimulatorCucumberIT {
}
