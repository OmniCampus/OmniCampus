package pt.ua.tqs.omnicampus.bdd;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

@Suite
@IncludeEngines("cucumber")
@SelectPackages("pt.ua.tqs.omnicampus.bdd")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "pt.ua.tqs.omnicampus.bdd")
/** JSON for Xray (PM5): the step-level detail, imported by the CI run on main. */
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME, value = "pretty, json:target/cucumber.json")
public class CucumberIT {
}
