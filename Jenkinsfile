// POC run - Jenkins declarative pipeline
//
// Same entry point as a local run: scripts/run.ps1 (Windows agent) or scripts/run.sh (Linux/macOS agent).
// Only prerequisite on the agent: a JDK 17+ (and Chrome, or internet access so Selenium Manager
// downloads Chrome for Testing).
//
// Exit codes of the run scripts:
//   0 = all green            -> SUCCESS
//   1 = sanity check failed  -> FAILURE (environment problem, tests not run)
//   2 = a test failed        -> UNSTABLE (application problem; JUnit shows which one)
//
// Secrets: none needed. To force the password of the created user, add a "Secret text" credential
// with id "bank-password" and set USE_BANK_PASSWORD_CREDENTIAL to true when starting the build.

pipeline {
    agent any

    parameters {
        booleanParam(name: 'USE_BANK_PASSWORD_CREDENTIAL', defaultValue: false,
                description: 'Use the Jenkins credential "bank-password" (Secret text) as BANK_PASSWORD')
        booleanParam(name: 'HEADLESS', defaultValue: true, description: 'Run Chrome without a window')
    }

    options {
        timeout(time: 20, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '30'))
        timestamps()
    }

    stages {
        stage('Run') {
            steps {
                script {
                    def rc
                    if (params.USE_BANK_PASSWORD_CREDENTIAL) {
                        withCredentials([string(credentialsId: 'bank-password', variable: 'BANK_PASSWORD')]) {
                            rc = runPoc()
                        }
                    } else {
                        rc = runPoc()
                    }
                    if (rc == 1) {
                        error('Sanity check failed: environment not ready, tests not run')
                    } else if (rc == 2) {
                        unstable('At least one end-to-end test failed')
                    } else if (rc != 0) {
                        error("Run script failed with exit code ${rc}")
                    }
                }
            }
        }
    }

    post {
        always {
            junit testResults: 'target/surefire-reports/*.xml', allowEmptyResults: true
            // Screenshot + page HTML of each failed test (see BrowserRule)
            archiveArtifacts artifacts: 'target/reports/failures/**', allowEmptyArchive: true
            publishHTML(target: [
                    reportName           : 'Surefire report',
                    reportDir            : 'target/reports',
                    reportFiles          : 'surefire.html',
                    keepAll              : true,
                    alwaysLinkToLastBuild: true,
                    allowMissing         : true
            ])
        }
    }
}

def runPoc() {
    def headless = "-Dbrowser.headless=${params.HEADLESS}"
    if (isUnix()) {
        return sh(returnStatus: true, script: "sh scripts/run.sh ${headless}")
    }
    // -File keeps the script's exit code (2 = tests failed); a direct call can report 1 instead.
    return bat(returnStatus: true, script: "powershell -NoProfile -ExecutionPolicy Bypass -File scripts\\run.ps1 ${headless}")
}
