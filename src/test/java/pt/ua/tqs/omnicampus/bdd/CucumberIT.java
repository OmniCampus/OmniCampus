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
// The JSON report is what CI imports into Xray on every push to main (QA Manual 2.3).
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME, value = "pretty, json:target/cucumber-reports/cucumber.json")
public class CucumberIT {
}
