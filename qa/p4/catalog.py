"""Capture only the reference codes and column bindings needed by the baseline regression."""
from pathlib import Path
import sys,json
sys.path.insert(0,str(Path('qa/p1').resolve()))
from check_sources import query

def snapshot():
    def load(statement):
        return [json.loads(' '.join(row)) for row in query('MySql',statement)]
    assert query('MySql',"SELECT COUNT(*) FROM dg_desensitize_rule WHERE del_flag='0';")==[['0']]
    return {
      'levels':load("SELECT JSON_OBJECT('id',id,'shortName',short_name,'validFlag',valid_flag+0) FROM dg_data_level WHERE del_flag=0 ORDER BY id;"),
      'dirs':load("SELECT JSON_OBJECT('id',id,'name',name,'code',code,'parentId',parent_id,'validFlag',valid_flag+0) FROM dg_data_category_cat WHERE del_flag=0 ORDER BY id;"),
      'categories':load("""SELECT JSON_OBJECT('id',c.id,'name',c.name,'catId',c.cat_id,'catName',d.name,'catCode',c.cat_code,'dataLevelId',l.id,'dataLevelShortName',l.short_name,'validFlag',c.valid_flag+0)
        FROM dg_data_category c JOIN dg_data_category_cat d ON d.id=c.cat_id AND d.code=c.cat_code JOIN dg_data_level l ON l.id=c.data_level_id WHERE c.del_flag=0 ORDER BY c.id;"""),
      'bindings':load("""SELECT JSON_OBJECT('id',b.id,'assetId',b.asset_id,'assetcolumnId',b.assetcolumn_id,'assetcolumnName',a.column_name,
        'dataCategoryId',c.id,'dataCategoryName',c.name,'dataLevelName',l.short_name,'validFlag',b.valid_flag+0)
        FROM dg_desensitize_assetcolumn b JOIN da_asset_column a ON a.id=b.assetcolumn_id AND a.asset_id=b.asset_id
        JOIN dg_data_category c ON b.data_category_id=c.id JOIN dg_data_level l ON c.data_level_id=l.id WHERE b.del_flag=0 ORDER BY b.id;""")
    }
if __name__=='__main__':
    print(json.dumps(snapshot(),ensure_ascii=False,indent=2))
