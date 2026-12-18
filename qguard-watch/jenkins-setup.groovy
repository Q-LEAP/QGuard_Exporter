// Q-Guard version watch - Jenkins setup (idempotent: run it again after any change of the values)
//
// Creates or updates, from a values file kept OUTSIDE the repository:
//   - the global properties QGUARD_ENVS, QGUARD_<ENV>_URL, QGUARD_<ENV>_TESTCASE, QGUARD_REPORT_TO
//   - the credential "qguard-account" (Q-Guard account) and, if smtp.host is set, "qguard-smtp"
//   - the SMTP settings of Email Extension (optional)
//   - the pipeline job (Pipeline script from SCM, qguard-watch/Jenkinsfile)
//
// Values file: template qguard-watch/jenkins-setup.example.properties. Path, first found:
//   system property qguard.setup, environment variable QGUARD_SETUP, $JENKINS_HOME/qguard-watch.properties
//
// How to run (admin):
//   - Manage Jenkins > Script Console: paste this file, Run;
//   - or: curl -u <user>:<api token> --data-urlencode "script@qguard-watch/jenkins-setup.groovy" <jenkins>/scriptText
// No plugin beyond the suggested ones (Pipeline, Git, Credentials, Email Extension).

import com.cloudbees.plugins.credentials.CredentialsProvider
import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import com.cloudbees.plugins.credentials.domains.Domain
import com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl
import hudson.util.Secret
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl
import hudson.slaves.EnvironmentVariablesNodeProperty
import jenkins.model.Jenkins
import jenkins.model.JenkinsLocationConfiguration

def j = Jenkins.get()

// ---- values
def path = System.getProperty('qguard.setup') ?: System.getenv('QGUARD_SETUP') ?: new File(j.rootDir, 'qguard-watch.properties').path
def file = new File(path)
if (!file.isFile()) {
    throw new IllegalStateException("Values file not found: ${path} (template: qguard-watch/jenkins-setup.example.properties)")
}
def p = new Properties()
file.withReader('UTF-8') { p.load(it) }
def need = { String k ->
    def v = p.getProperty(k)?.trim()
    if (!v) { throw new IllegalStateException("Missing value '${k}' in ${path}") }
    v
}
def report = []

// ---- global properties
def envs = need('qguard.envs').split(',')*.trim().findAll { it }*.toUpperCase()
def props = j.globalNodeProperties.getAll(EnvironmentVariablesNodeProperty)
def envProp = props ? props[0] : new EnvironmentVariablesNodeProperty()
if (!props) { j.globalNodeProperties.add(envProp) }
def vars = envProp.envVars
vars.put('QGUARD_ENVS', envs.join(','))
envs.each { e ->
    vars.put("QGUARD_${e}_URL".toString(), need("qguard.${e}.url").replaceAll('/+$', ''))
    vars.put("QGUARD_${e}_TESTCASE".toString(), need("qguard.${e}.testcase"))
    def setupTc = p.getProperty("qguard.${e}.setup".toString())?.trim()
    if (setupTc) { vars.put("QGUARD_${e}_SETUP_TESTCASE".toString(), setupTc) } else { vars.remove("QGUARD_${e}_SETUP_TESTCASE".toString()) }
}
vars.put('QGUARD_REPORT_TO', need('report.to'))
vars.remove('QGUARD_LOCAL_SOURCE')   // trial setting, never for the real job
j.save()
report << "global properties: ${vars.keySet().findAll { it.startsWith('QGUARD') }.sort().join(', ')}"

// ---- credentials
def store = SystemCredentialsProvider.getInstance().getStore()
def upsert = { String id, String description, String user, String password ->
    def existing = CredentialsProvider.lookupCredentialsInItemGroup(UsernamePasswordCredentialsImpl, j, null, null).find { it.id == id }
    def c = new UsernamePasswordCredentialsImpl(CredentialsScope.GLOBAL, id, description, user, password)
    if (existing) { store.updateCredentials(Domain.global(), existing, c) } else { store.addCredentials(Domain.global(), c) }
    report << "credential ${id}: ${existing ? 'updated' : 'created'}"
}
upsert('qguard-account', 'Q-Guard account used by the version watch (export)', need('qguard.username'), need('qguard.password'))

// Optional: password of the tested app's test account, injected in place of the masked "********" values of
// the export (Q-Guard never exports a masked value in clear). Secret text "bankapp-poc-password".
def appPassword = p.getProperty('bankapp.password')?.trim()
if (appPassword) {
    def sid = 'bankapp-poc-password'
    def existingSecret = CredentialsProvider.lookupCredentialsInItemGroup(StringCredentialsImpl, j, null, null).find { it.id == sid }
    def secret = new StringCredentialsImpl(CredentialsScope.GLOBAL, sid, 'BankApp test account password (PoC Exporter), injected into exports', Secret.fromString(appPassword))
    if (existingSecret) { store.updateCredentials(Domain.global(), existingSecret, secret) } else { store.addCredentials(Domain.global(), secret) }
    report << "credential ${sid}: ${existingSecret ? 'updated' : 'created'}"
} else {
    report << 'credential bankapp-poc-password: skipped (bankapp.password empty)'
}

// ---- SMTP (optional)
def smtpHost = p.getProperty('smtp.host')?.trim()
if (smtpHost) {
    upsert('qguard-smtp', 'SMTP account for the Q-Guard watch report', need('smtp.username'), need('smtp.password'))
    def from = p.getProperty('smtp.from')?.trim() ?: need('smtp.username')
    JenkinsLocationConfiguration.get().with { it.adminAddress = from; it.save() }
    def d = j.getDescriptorByType(hudson.plugins.emailext.ExtendedEmailPublisherDescriptor)
    def account = new hudson.plugins.emailext.MailAccount()
    account.smtpHost = smtpHost
    account.smtpPort = (p.getProperty('smtp.port')?.trim() ?: '587')
    account.useTls = Boolean.parseBoolean(p.getProperty('smtp.tls')?.trim() ?: 'true')
    account.credentialsId = 'qguard-smtp'
    d.mailAccount = account
    d.defaultContentType = 'text/html'
    d.save()
    report << "SMTP: ${smtpHost}:${account.smtpPort} tls=${account.useTls} from=${from}"
} else {
    report << 'SMTP: skipped (smtp.host empty)'
}

// ---- job
def name = p.getProperty('job.name')?.trim() ?: 'qguard-version-watch'
def repo = p.getProperty('job.repository')?.trim() ?: 'https://github.com/Q-LEAP/QGuard_Exporter.git'
def branch = p.getProperty('job.branch')?.trim() ?: '*/main'
def esc = { String s -> s.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;') }
def xml = """<?xml version='1.1' encoding='UTF-8'?>
<flow-definition plugin="workflow-job">
  <description>Q-Guard version watch: every day at 05:00, export check of each new Q-Guard version (docs/QGUARD-WATCH.md). Created by qguard-watch/jenkins-setup.groovy.</description>
  <keepDependencies>false</keepDependencies>
  <properties/>
  <definition class="org.jenkinsci.plugins.workflow.cps.CpsScmFlowDefinition" plugin="workflow-cps">
    <scm class="hudson.plugins.git.GitSCM" plugin="git">
      <configVersion>2</configVersion>
      <userRemoteConfigs><hudson.plugins.git.UserRemoteConfig><url>${esc(repo)}</url></hudson.plugins.git.UserRemoteConfig></userRemoteConfigs>
      <branches><hudson.plugins.git.BranchSpec><name>${esc(branch)}</name></hudson.plugins.git.BranchSpec></branches>
      <doGenerateSubmoduleConfigurations>false</doGenerateSubmoduleConfigurations>
      <submoduleCfg class="empty-list"/>
      <extensions/>
    </scm>
    <scriptPath>qguard-watch/Jenkinsfile</scriptPath>
    <lightweight>true</lightweight>
  </definition>
  <triggers/>
  <disabled>false</disabled>
</flow-definition>"""
def job = j.getItemByFullName(name)
def stream = new ByteArrayInputStream(xml.getBytes('UTF-8'))
if (job) {
    // keep the parameters and the 05:00 trigger the Jenkinsfile registered on its last run
    job.definition = new org.jenkinsci.plugins.workflow.cps.CpsScmFlowDefinition(
            new hudson.plugins.git.GitSCM(repo).with { it.branches = [new hudson.plugins.git.BranchSpec(branch)]; it },
            'qguard-watch/Jenkinsfile').with { it.lightweight = true; it }
    job.save()
    report << "job ${name}: updated (${repo} ${branch})"
} else {
    j.createProjectFromXML(name, stream)
    report << "job ${name}: created (${repo} ${branch}); run it once (Build with Parameters) to register its parameters and the 05:00 trigger"
}

println "Q-Guard watch setup from ${path}:"
report.each { println " - ${it}" }
