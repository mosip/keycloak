# Keycloak

## Introduction
An organisation may use any OAuth 2.0 compliant Identity Access Management (IAM) system with MOSIP.  Here we provide k8s installation procedure for **Keycloak** which is the default supported IAM with MOSIP.

- It is recommended to have two seperate installations of keycloak;
  1. One for organisation wide access to Rancher in order to access different clusters there which is already installed [here](../../rancher/keycloak/README.md). It is installed in the rancher cluster the same will be only one throughout the organisation.
  1. Second installation of keycloak will be in the MOSIP cluster as external dependency for every MOSIP cluster. This will be used by MOSIP modules for authentication and authorization.

## Prerequisites
The `install.sh` script here assumes that configmap `global` is already there in the default namespace. 

## Install
* Use the `install.sh` provided in this directory. This installs chart `mosip/keycloak` 7.1.18 with the Keycloak 26 image `mosipqa/mosip-keycloak-26:develop`. Context path stays `/auth`. 
* To further configure `values.yaml` and for any other info, refer [here](https://github.com/bitnami/charts/tree/master/bitnami/keycloak). 
```
$ ./install.sh <kubeconfig file for this cluster>
```
* Bitnami keycloak chart here installs postgres too.  If you already have an external postgres DB, point to the same while installing.
* For postgres persistence the chart uses default storage class available with the cluster.

## External PostgreSQL Database
`install.sh` prompts for the database to use before installing the chart:
1. **Bundled in-cluster PostgreSQL** (default) -- unchanged behavior, installed as part of the `mosip/keycloak` chart.
2. **Existing shared external PostgreSQL server** -- points Keycloak at an external Postgres server (e.g. the same one the rest of a MOSIP cluster's modules use, in a `postgres` namespace) instead of running a dedicated in-cluster Postgres pod for Keycloak.

If you choose option 2, you're then asked whether to reuse the cluster's existing DB host/port config and superuser credential (`postgres-setup-config` ConfigMap / `postgres-postgresql` Secret, copied from the `postgres` namespace via `copy_cm.sh`/`copy_secrets.sh`), or provide your own host/port/superuser details plus an existing Secret already present in the `keycloak` namespace.

Either way, the Keycloak database user gets a **dedicated password** -- it is never reused from any other module's database credentials. This is generated only once, the first time `install.sh` runs and finds no `keycloak-db-credentials` Secret in the `keycloak` namespace; every later run reuses whatever password is already in that Secret rather than regenerating it. There is no automatic credential rotation -- to rotate the password, delete the `keycloak-db-credentials` Secret yourself (the next `install.sh` run will then generate a new one and sync it to the database role via `keycloak-db-init`).

The database, role, and grants are then created via a one-shot Job (`keycloak-db-init-job.yaml`), which checks whether the database/role already exist and skips creating them if so (safe to re-run). If this Job fails, it is left as `Failed` for inspection (`kubectl logs -n keycloak job/keycloak-db-init`) rather than the install script attempting to recover automatically.

The Job only creates an empty database, role, and grants -- it does not copy any existing data from the bundled PostgreSQL PVC.

### Migration from bundled PostgreSQL
Before selecting external PostgreSQL for an existing Keycloak installation:
1. Export the bundled Keycloak PostgreSQL database.
2. Restore the export into the target external `bitnami_keycloak` database.
3. Validate the restored Keycloak schema and required realm data.
4. Run `install.sh` with external PostgreSQL only after validation succeeds.
* While deleting helm chart note that PVC, PV do not get removed for Statefulset. This also means that passwords will be same as before. Delete them explicity if you need to. CAUTION: all persistent data will be erased if you delete PV.
* To retain data even after PV deletion use a storage class that supports "Retain".  On AWS, you may install `gp2-retain` storage class given here and specify the same while installing Keycloak helm chart.

## Existing Keycloak
* In case you have not installed Keycloak by above method, and already have an instance running, make sure Kubernetes configmap and secret is created in namespace `keycloak` as expected in [keycloak-init](https://github.com/mosip/mosip-helm/blob/develop/charts/keycloak-init/values.yaml):
  ```
  keycloak:
    host:
      existingConfigMap: keycloak-host
      key: keycloak-host-url
    admin:
      userName:
        existingConfigMap: keycloak-env-vars
        key: KEYCLOAK_ADMIN_USER
      secret:
        existingSecret: keycloak
        key: admin-password
  ```

## Secret change
In case you change admin password directly from console, then update the secret as well:
```
$ ./update_secret.sh <admin new password> <kubeconfig file for this cluster>
```
You may get the current admin password:
```
$ ./get_pwd.sh <kubeconfig file for this cluster>
```

## Keycloak docker version
`install.sh` keeps chart `mosip/keycloak` **7.1.18** and sets the image to `mosipqa/mosip-keycloak-26:develop` (Keycloak 26.8.3). The chart still creates the StatefulSet, the `keycloak` Secret, and the `keycloak-env-vars` ConfigMap. The 16.1.1 image is not installed.

## Keycloak Init
To populate base data of MOSIP, run Keycloak Init job:
```
$ ./keycloak_init.sh <kubeconfig file for mosip cluster>
```

## Frontend URL
- Navigate to keycloak admin console.
- Navigate to `Mosip` realm.
- Configure *Frontend URL* property in *Realm Settings* page. Value for the frontend url should be: `https://<mosip-iam-external-host>/auth`. Eg: `https://iam.sandbox.mosip.net/auth`.
- Save it.

Automated this as part of keycloak-init

## Enable Multi Languages in keycloak
- Navigate to the keycloak admin console.
- Navigate to `Mosip` realm.
- Navigate to `Realms Settings` ----> `Themes`.
- Enable `Internationalization Enabled`.
- Set languages in `Supported Locales`.
- Click on `Save`.
  ![keycloak-1.png](../../docs/images/keycloak-1.png)
- Confirm via checking languages in `Mosip` admin login page `https://iam.sandbox.xyz.net/auth/admin/mosip/console/`.
  ![img.png](../../docs/images/keycloak-2.png)

TODO: Automate this as part of keycloak-init

## EXPORT 

### Export from Keycloak 26 (chart 7.1.18, image mosip-keycloak-26)
The 26 image does not read `KEYCLOAK_EXTRA_ARGS` or write `/opt/bitnami/keycloak/standalone/keycloak-export/`. Export the `mosip` realm from a running pod with `/opt/keycloak/bin/kc.sh export`, then copy the directory out with `kubectl cp`.

## IMPORT

### Import to Keycloak 26 ( Helm chart version: 7.1.18 )
* Run `install.sh` to deploy Keycloak 26.
  ```sh
  ./install.sh
  ```
* `upload_scripts` is not part of this server. Import the realm and users from the admin console, or run `keycloak-init`.

### Import Realm via Keycloak UI
* Login to keycloak Admin console, Navigate `Master` realm and Click on `Add Realm`.
* Click on the `select file` to Import the keycloak realm. Select keycloak exported realm JSON file.
* Set realm name to `mosip` and click on `create`.
  ![keycloak-4.png](../../docs/images/keycloak-4.png)

### Import Users via Keycloak UI
* Login to keycloak Admin console, Navigate to `Mosip` realm.
* Click on `Import` ---> Select `Exported json file` and click on `Import`.
  ![keycloak-3.png](../../docs/images/keycloak-3.png)

### IMPORT INIT

* Update realm, roles, clients, & service account client roles details in `import-init-values.yaml`.
* run `import-init.sh`
  ```sh
  ./import-init.sh
  ```
